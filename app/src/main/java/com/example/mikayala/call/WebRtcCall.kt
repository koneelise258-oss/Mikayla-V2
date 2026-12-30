package com.example.mikayala.call

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import org.webrtc.AudioTrack
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import org.webrtc.audio.JavaAudioDeviceModule
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Lecture / écriture de la ligne d'un appel (table call_signals). */
interface CallSignaling {
    suspend fun fetch(callId: String): JSONObject?
    suspend fun update(callId: String, fields: JSONObject): Boolean
    /** Serveurs relais (TURN) temporaires, au format JSON { "iceServers": ... } ; null si indisponibles. */
    suspend fun iceServers(): String? = null
}

/**
 * Appel audio/vidéo réel entre les deux téléphones (WebRTC, pair à pair).
 *
 * - Survit au bouton Accueil, au changement d'application et à la rotation : piloté par [CallForegroundService].
 * - Permet de passer facilement d'un appel vocal à un appel vidéo (renégociation SDP sur call_signals).
 */
class WebRtcCall(
    context: Context,
    val callId: String,
    val isCaller: Boolean,
    val isVideo: Boolean,
    private val signaling: CallSignaling,
    val partnerName: String = "",
    val partnerAvatarUrl: String = ""
) {
    enum class State { PREPARING, RINGING, CONNECTING, CONNECTED, ENDED, FAILED }

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sdpMutex = Mutex()

    private val _state = MutableStateFlow(State.PREPARING)
    val state: StateFlow<State> = _state.asStateFlow()

    /** Raison lisible de la fin de l'appel (affichée brièvement). */
    @Volatile var endReason: String = ""
        private set

    private val _remoteVideo = MutableStateFlow<VideoTrack?>(null)
    val remoteVideo: StateFlow<VideoTrack?> = _remoteVideo.asStateFlow()
    private val _localVideo = MutableStateFlow<VideoTrack?>(null)
    val localVideo: StateFlow<VideoTrack?> = _localVideo.asStateFlow()

    private val _videoActive = MutableStateFlow(isVideo)
    /** Vrai dès que l'appel comporte de la vidéo (initialement ou après passage audio → vidéo). */
    val videoActive: StateFlow<Boolean> = _videoActive.asStateFlow()

    private val _upgradingVideo = MutableStateFlow(false)
    val upgradingVideo: StateFlow<Boolean> = _upgradingVideo.asStateFlow()

    private val _micOn = MutableStateFlow(true)
    val micOn: StateFlow<Boolean> = _micOn.asStateFlow()
    private val _cameraOn = MutableStateFlow(isVideo)
    val cameraOn: StateFlow<Boolean> = _cameraOn.asStateFlow()
    private val _frontCamera = MutableStateFlow(true)
    /** Caméra avant active (aperçu en miroir) ou arrière. */
    val frontCamera: StateFlow<Boolean> = _frontCamera.asStateFlow()
    private val _speakerOn = MutableStateFlow(isVideo)
    val speakerOn: StateFlow<Boolean> = _speakerOn.asStateFlow()

    /** Début de la communication (ms), 0 tant que ce n'est pas connecté. */
    @Volatile var connectedAt: Long = 0L
        private set

    val eglBase: EglBase = EglBase.create()

    private var factory: PeerConnectionFactory? = null
    private var peer: PeerConnection? = null
    private var audioTrack: AudioTrack? = null
    private var videoSource: VideoSource? = null
    private var capturer: CameraVideoCapturer? = null
    private var textureHelper: SurfaceTextureHelper? = null
    @Volatile private var gatheringDone = CompletableDeferred<Unit>()
    private var mainJob: Job? = null
    @Volatile private var finished = false
    @Volatile private var started = false

    // Suivi SDP pour la renégociation audio ↔ vidéo sans nouvelle colonne SQL
    @Volatile private var lastLocalOfferSdp: String = ""
    @Volatile private var lastRemoteOfferSdp: String = ""
    @Volatile private var lastRemoteAnswerSdp: String = ""
    @Volatile private var awaitingRenegotiationAnswer: Boolean = false

    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var previousAudioMode = AudioManager.MODE_NORMAL

    fun isFinished(): Boolean = finished

    fun start() {
        synchronized(this) {
            if (started || finished) return
            started = true
        }
        CallForegroundService.start(
            context = appContext,
            call = this,
            partnerName = partnerName,
            isIncoming = !isCaller,
            partnerAvatarUrl = partnerAvatarUrl
        )
        mainJob = scope.launch {
            try {
                setupMedia()
                if (isCaller) runCaller() else runCallee()
                monitorUntilEnd()
            } catch (_: kotlinx.coroutines.CancellationException) {
                // fin normale
            } catch (e: Exception) {
                Log.e(TAG, "Appel en échec : ${e.message}", e)
                endReason = "Connexion impossible"
                finish(State.FAILED, remoteStatus = "ended")
            }
        }
    }

    // ---------------------------------------------------------------- médias

    private suspend fun setupMedia() {
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(appContext).createInitializationOptions()
        )
        val adm = JavaAudioDeviceModule.builder(appContext)
            .setUseHardwareAcousticEchoCanceler(true)
            .setUseHardwareNoiseSuppressor(true)
            .createAudioDeviceModule()
        val f = PeerConnectionFactory.builder()
            .setAudioDeviceModule(adm)
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(eglBase.eglBaseContext, true, true))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(eglBase.eglBaseContext))
            .createPeerConnectionFactory()
        factory = f

        val relays = fetchRelayServers()
        val iceServers = listOf(
            PeerConnection.IceServer.builder(listOf("stun:stun.l.google.com:19302", "stun:stun1.l.google.com:19302")).createIceServer(),
            PeerConnection.IceServer.builder("stun:stun.cloudflare.com:3478").createIceServer()
        ) + relays
        Log.i(TAG, "Serveurs relais TURN : ${relays.size}")
        val config = PeerConnection.RTCConfiguration(iceServers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_ONCE
        }
        peer = f.createPeerConnection(config, observer) ?: throw IllegalStateException("PeerConnection indisponible")

        val audioSource = f.createAudioSource(MediaConstraints())
        audioTrack = f.createAudioTrack("mik_audio", audioSource).also { peer?.addTrack(it, listOf("mik")) }

        if (isVideo) startCamera(f)

        previousAudioMode = audioManager.mode
        audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
        applySpeaker(_speakerOn.value)
    }

    private suspend fun fetchRelayServers(): List<PeerConnection.IceServer> {
        val raw = try {
            withTimeoutOrNull(5_000L) { signaling.iceServers() }
        } catch (e: Exception) {
            Log.w(TAG, "Relais TURN indisponible : ${e.message}"); null
        } ?: return emptyList()
        return try { parseIceServers(raw) } catch (e: Exception) {
            Log.w(TAG, "Relais TURN illisible : ${e.message}"); emptyList()
        }
    }

    private fun parseIceServers(raw: String): List<PeerConnection.IceServer> {
        val root = JSONObject(raw)
        val node = root.opt("iceServers") ?: return emptyList()
        val entries = when (node) {
            is org.json.JSONArray -> (0 until node.length()).mapNotNull { node.optJSONObject(it) }
            is JSONObject -> listOf(node)
            else -> emptyList()
        }
        return entries.mapNotNull { e ->
            val urls = when (val u = e.opt("urls")) {
                is org.json.JSONArray -> (0 until u.length()).map { u.optString(it) }
                is String -> listOf(u)
                else -> emptyList()
            }.filter { it.startsWith("turn:") || it.startsWith("turns:") || it.startsWith("stun:") }
            if (urls.isEmpty()) return@mapNotNull null
            val b = PeerConnection.IceServer.builder(urls)
            val user = e.optString("username")
            val pass = e.optString("credential")
            if (user.isNotBlank() && pass.isNotBlank()) b.setUsername(user).setPassword(pass)
            b.createIceServer()
        }
    }

    private fun startCamera(f: PeerConnectionFactory): Boolean {
        if (_localVideo.value != null) {
            _localVideo.value?.setEnabled(true)
            _cameraOn.value = true
            return true
        }
        return try {
            val enumerator: org.webrtc.CameraEnumerator =
                if (Camera2Enumerator.isSupported(appContext)) Camera2Enumerator(appContext)
                else org.webrtc.Camera1Enumerator(false)
            val name = enumerator.deviceNames.firstOrNull { enumerator.isFrontFacing(it) }
                ?: enumerator.deviceNames.firstOrNull() ?: return false
            _frontCamera.value = enumerator.isFrontFacing(name)
            val cap = enumerator.createCapturer(name, null) ?: return false
            val helper = SurfaceTextureHelper.create("mik_capture", eglBase.eglBaseContext)
            val source = f.createVideoSource(false)
            cap.initialize(helper, appContext, source.capturerObserver)
            val profile = com.example.mikayala.util.DeviceProfile.current(appContext)
            val attempts = listOf(
                Triple(profile.videoCallWidth, profile.videoCallHeight, profile.videoCallFps),
                Triple(480, 360, 15),
                Triple(320, 240, 15)
            ).distinct()
            var startedCapture = false
            for ((w, h, fps) in attempts) {
                try {
                    cap.startCapture(w, h, fps)
                    Log.i(TAG, "Capture vidéo démarrée en ${w}x${h} @ ${fps}fps (${profile.tier})")
                    startedCapture = true
                    break
                } catch (e: Exception) {
                    Log.w(TAG, "Capture ${w}x${h}@${fps} refusée : ${e.message}")
                }
            }
            if (!startedCapture) {
                try { helper.dispose() } catch (_: Exception) {}
                try { source.dispose() } catch (_: Exception) {}
                try { cap.dispose() } catch (_: Exception) {}
                _cameraOn.value = false
                return false
            }
            val track = f.createVideoTrack("mik_video", source)
            val existingSender = peer?.senders?.firstOrNull { it.track()?.kind() == "video" }
            val sender = if (existingSender != null) {
                existingSender.setTrack(track, true)
                existingSender
            } else {
                peer?.addTrack(track, listOf("mik"))
            }
            // Limite de débit adaptée au téléphone pour garder l'appel fluide sans chauffer
            runCatching {
                sender?.let { s ->
                    val params = s.parameters
                    params.encodings.forEach { enc ->
                        enc.maxBitrateBps = profile.videoMaxBitrateBps
                        enc.maxFramerate = profile.videoCallFps
                    }
                    s.parameters = params
                }
            }
            capturer = cap; textureHelper = helper; videoSource = source
            _localVideo.value = track
            _cameraOn.value = true
            true
        } catch (e: Exception) {
            Log.w(TAG, "Caméra indisponible : ${e.message}")
            _cameraOn.value = false
            false
        }
    }

    // ------------------------------------------------------------ signalisation

    private var ringback: android.media.ToneGenerator? = null

    private fun startRingback() {
        if (ringback != null) return
        ringback = try {
            android.media.ToneGenerator(AudioManager.STREAM_VOICE_CALL, 70).also {
                it.startTone(android.media.ToneGenerator.TONE_SUP_RINGTONE)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Tonalité d'attente indisponible : ${e.message}")
            null
        }
    }

    private fun stopRingback() {
        val tg = ringback ?: return
        ringback = null
        try { tg.stopTone() } catch (_: Exception) {}
        try { tg.release() } catch (_: Exception) {}
    }

    private suspend fun runCaller() {
        _state.value = State.RINGING
        startRingback()
        val sdp = sdpMutex.withLock {
            gatheringDone = CompletableDeferred()
            val offer = createSdp(offer = true, wantVideo = _videoActive.value)
            setSdp(local = true, desc = offer)
            awaitGathering()
            (peer?.localDescription?.description ?: offer.description).also {
                lastLocalOfferSdp = it
            }
        }
        if (!signaling.update(callId, JSONObject().put("offer_sdp", sdp))) {
            delay(1000)
            if (!signaling.update(callId, JSONObject().put("offer_sdp", sdp))) throw IllegalStateException("offre non enregistrée")
        }
        val deadline = System.currentTimeMillis() + RING_TIMEOUT_MS
        while (!finished && System.currentTimeMillis() < deadline) {
            val row = signaling.fetch(callId)
            val status = row?.optString("status").orEmpty()
            if (status in END_STATUSES) {
                endReason = if (status == "declined") "Appel refusé" else "Appel terminé"
                finish(State.ENDED, remoteStatus = null)
                return
            }
            val answer = row?.optString("answer_sdp").orEmpty().takeIf { it.isNotBlank() && it != "null" }
            if (answer != null) {
                stopRingback()
                _state.value = State.CONNECTING
                sdpMutex.withLock {
                    lastRemoteAnswerSdp = answer
                    setSdp(local = false, desc = SessionDescription(SessionDescription.Type.ANSWER, answer))
                }
                return
            }
            delay(1000)
        }
        if (!finished) {
            endReason = "Pas de réponse"
            finish(State.ENDED, remoteStatus = "missed")
        }
    }

    private suspend fun runCallee() {
        _state.value = State.CONNECTING
        var offer: String? = null
        val deadline = System.currentTimeMillis() + 25_000L
        while (!finished && offer == null && System.currentTimeMillis() < deadline) {
            val row = signaling.fetch(callId)
            val status = row?.optString("status").orEmpty()
            if (status in END_STATUSES) {
                endReason = "Appel terminé"
                finish(State.ENDED, remoteStatus = null)
                return
            }
            offer = row?.optString("offer_sdp").orEmpty().takeIf { it.isNotBlank() && it != "null" }
            if (offer == null) delay(700)
        }
        if (offer == null) {
            endReason = "Connexion impossible"
            finish(State.FAILED, remoteStatus = "ended")
            return
        }
        val sdp = sdpMutex.withLock {
            lastRemoteOfferSdp = offer
            setSdp(local = false, desc = SessionDescription(SessionDescription.Type.OFFER, offer))
            gatheringDone = CompletableDeferred()
            val answer = createSdp(offer = false, wantVideo = _videoActive.value)
            setSdp(local = true, desc = answer)
            awaitGathering()
            (peer?.localDescription?.description ?: answer.description).also {
                lastRemoteAnswerSdp = it
            }
        }
        val ok = signaling.update(
            callId,
            JSONObject().put("answer_sdp", sdp).put("status", "active").put("answered_at", System.currentTimeMillis())
        )
        if (!ok) throw IllegalStateException("réponse non enregistrée")
    }

    /** Surveille la fin de l'appel côté partenaire, la renégociation vidéo et l'échec de connexion. */
    private suspend fun monitorUntilEnd() {
        val connectDeadline = System.currentTimeMillis() + 30_000L
        while (!finished) {
            delay(1500)
            if (finished) break
            val row = signaling.fetch(callId)
            val status = row?.optString("status").orEmpty()
            if (status in END_STATUSES) {
                endReason = "Appel terminé"
                finish(State.ENDED, remoteStatus = null)
                break
            }
            if (connectedAt == 0L && System.currentTimeMillis() > connectDeadline) {
                endReason = "Connexion impossible (réseau)"
                finish(State.FAILED, remoteStatus = "ended")
                break
            }
            handleVideoRenegotiation(row)
        }
    }

    private suspend fun handleVideoRenegotiation(row: JSONObject?) {
        if (row == null || finished) return
        val callType = row.optString("call_type").orEmpty()
        val offerSdp = row.optString("offer_sdp").orEmpty().takeIf { it.isNotBlank() && it != "null" }
        val answerSdp = row.optString("answer_sdp").orEmpty().takeIf { it.isNotBlank() && it != "null" }

        // 1) Réponse à notre propre demande de passage en vidéo
        if (awaitingRenegotiationAnswer && answerSdp != null && answerSdp != lastRemoteAnswerSdp) {
            try {
                sdpMutex.withLock {
                    if (peer?.signalingState() == PeerConnection.SignalingState.HAVE_LOCAL_OFFER) {
                        setSdp(local = false, desc = SessionDescription(SessionDescription.Type.ANSWER, answerSdp))
                        lastRemoteAnswerSdp = answerSdp
                        awaitingRenegotiationAnswer = false
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Réponse renégociation vidéo ignorée : ${e.message}")
            }
            return
        }

        // 2) Le partenaire a activé la vidéo et envoyé une nouvelle offre SDP
        if (callType == "video" &&
            !awaitingRenegotiationAnswer &&
            offerSdp != null &&
            offerSdp != lastRemoteOfferSdp &&
            offerSdp != lastLocalOfferSdp &&
            peer?.signalingState() == PeerConnection.SignalingState.STABLE
        ) {
            try {
                sdpMutex.withLock {
                    lastRemoteOfferSdp = offerSdp
                    setSdp(local = false, desc = SessionDescription(SessionDescription.Type.OFFER, offerSdp))
                    gatheringDone = CompletableDeferred()
                    val ans = createSdp(offer = false, wantVideo = true)
                    setSdp(local = true, desc = ans)
                    awaitGathering()
                    val sdp = peer?.localDescription?.description ?: ans.description
                    lastRemoteAnswerSdp = sdp
                    signaling.update(callId, JSONObject().put("answer_sdp", sdp).put("call_type", "video"))
                }
                if (!_videoActive.value) {
                    _videoActive.value = true
                    applySpeaker(true)
                    _speakerOn.value = true
                    CallForegroundService.update(appContext, this, partnerName)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Renégociation vidéo entrante échouée : ${e.message}")
            }
        }
    }

    /** Passer facilement d'un appel vocal à un appel vidéo (ou activer sa caméra si l'autre a déjà la vidéo). */
    fun upgradeToVideo(onResult: (Boolean) -> Unit = {}) {
        if (finished || _upgradingVideo.value) return
        _upgradingVideo.value = true
        val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
        val notifyResult: (Boolean) -> Unit = { ok -> mainHandler.post { onResult(ok) } }
        scope.launch {
            try {
                val f = factory ?: run {
                    _upgradingVideo.value = false
                    notifyResult(false)
                    return@launch
                }
                val cameraStarted = startCamera(f)
                if (!cameraStarted) {
                    _upgradingVideo.value = false
                    notifyResult(false)
                    return@launch
                }
                _videoActive.value = true
                applySpeaker(true)
                _speakerOn.value = true
                CallForegroundService.update(appContext, this@WebRtcCall, partnerName)

                // Attendre que la connexion soit stable avant de renégocier l'offre vidéo
                var waitMs = 0
                while (!finished && peer?.signalingState() != PeerConnection.SignalingState.STABLE && waitMs < 5000) {
                    delay(250)
                    waitMs += 250
                }
                if (!finished && peer?.signalingState() == PeerConnection.SignalingState.STABLE) {
                    val offerSdp = sdpMutex.withLock {
                        gatheringDone = CompletableDeferred()
                        val offer = createSdp(offer = true, wantVideo = true)
                        setSdp(local = true, desc = offer)
                        awaitGathering()
                        (peer?.localDescription?.description ?: offer.description).also {
                            lastLocalOfferSdp = it
                        }
                    }
                    awaitingRenegotiationAnswer = true
                    signaling.update(
                        callId,
                        JSONObject()
                            .put("call_type", "video")
                            .put("offer_sdp", offerSdp)
                            .put("answer_sdp", "")
                    )
                }
                _upgradingVideo.value = false
                notifyResult(true)
            } catch (e: Exception) {
                Log.w(TAG, "Passage en vidéo impossible : ${e.message}")
                _upgradingVideo.value = false
                notifyResult(false)
            }
        }
    }

    private suspend fun awaitGathering() {
        withTimeoutOrNull(5_000L) { gatheringDone.await() }
    }

    private suspend fun createSdp(offer: Boolean, wantVideo: Boolean): SessionDescription = suspendCancellableCoroutine { cont ->
        val constraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveVideo", wantVideo.toString()))
        }
        val obs = object : SdpObserver {
            override fun onCreateSuccess(desc: SessionDescription) { if (cont.isActive) cont.resume(desc) }
            override fun onCreateFailure(error: String?) { if (cont.isActive) cont.resumeWithException(IllegalStateException(error ?: "createSdp")) }
            override fun onSetSuccess() {}
            override fun onSetFailure(error: String?) {}
        }
        val pc = peer
        if (pc == null) cont.resumeWithException(IllegalStateException("pas de connexion"))
        else if (offer) pc.createOffer(obs, constraints) else pc.createAnswer(obs, constraints)
    }

    private suspend fun setSdp(local: Boolean, desc: SessionDescription): Unit = suspendCancellableCoroutine { cont ->
        val obs = object : SdpObserver {
            override fun onCreateSuccess(desc: SessionDescription) {}
            override fun onCreateFailure(error: String?) {}
            override fun onSetSuccess() { if (cont.isActive) cont.resume(Unit) }
            override fun onSetFailure(error: String?) { if (cont.isActive) cont.resumeWithException(IllegalStateException(error ?: "setSdp")) }
        }
        val pc = peer
        if (pc == null) cont.resumeWithException(IllegalStateException("pas de connexion"))
        else if (local) pc.setLocalDescription(obs, desc) else pc.setRemoteDescription(obs, desc)
    }

    private val observer = object : PeerConnection.Observer {
        override fun onIceGatheringChange(state: PeerConnection.IceGatheringState?) {
            if (state == PeerConnection.IceGatheringState.COMPLETE) gatheringDone.complete(Unit)
        }
        override fun onConnectionChange(newState: PeerConnection.PeerConnectionState?) {
            when (newState) {
                PeerConnection.PeerConnectionState.CONNECTED -> {
                    val firstConnect = connectedAt == 0L
                    if (firstConnect) connectedAt = System.currentTimeMillis()
                    _state.value = State.CONNECTED
                    if (firstConnect) {
                        CallForegroundService.update(appContext, this@WebRtcCall, partnerName)
                    }
                }
                PeerConnection.PeerConnectionState.FAILED -> {
                    endReason = "Connexion perdue"
                    scope.launch { finish(State.FAILED, remoteStatus = "ended") }
                }
                else -> {}
            }
        }
        override fun onTrack(transceiver: RtpTransceiver?) {
            val track = transceiver?.receiver?.track()
            if (track is VideoTrack) {
                _remoteVideo.value = track
                if (!_videoActive.value) {
                    _videoActive.value = true
                    applySpeaker(true)
                    _speakerOn.value = true
                    CallForegroundService.update(appContext, this@WebRtcCall, partnerName)
                }
            }
        }
        override fun onAddTrack(receiver: RtpReceiver?, streams: Array<out MediaStream>?) {
            val track = receiver?.track()
            if (track is VideoTrack) {
                _remoteVideo.value = track
                if (!_videoActive.value) {
                    _videoActive.value = true
                    applySpeaker(true)
                    _speakerOn.value = true
                    CallForegroundService.update(appContext, this@WebRtcCall, partnerName)
                }
            }
        }
        override fun onSignalingChange(state: PeerConnection.SignalingState?) {}
        override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) {}
        override fun onIceConnectionReceivingChange(receiving: Boolean) {}
        override fun onIceCandidate(candidate: IceCandidate?) {}
        override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) {}
        override fun onAddStream(stream: MediaStream?) {}
        override fun onRemoveStream(stream: MediaStream?) {}
        override fun onDataChannel(channel: org.webrtc.DataChannel?) {}
        override fun onRenegotiationNeeded() {}
    }

    // ------------------------------------------------------------- commandes

    private fun applySpeaker(on: Boolean) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (on) {
                    val speaker = audioManager.availableCommunicationDevices
                        .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                    if (speaker != null) audioManager.setCommunicationDevice(speaker)
                } else {
                    audioManager.clearCommunicationDevice()
                }
            } else {
                @Suppress("DEPRECATION")
                audioManager.isSpeakerphoneOn = on
            }
        } catch (_: Exception) {
            try {
                @Suppress("DEPRECATION")
                audioManager.isSpeakerphoneOn = on
            } catch (_: Exception) {}
        }
    }

    fun toggleMic() {
        val on = !_micOn.value
        audioTrack?.setEnabled(on)
        _micOn.value = on
    }

    fun toggleSpeaker() {
        val on = !_speakerOn.value
        applySpeaker(on)
        _speakerOn.value = on
    }

    fun toggleCamera() {
        val track = _localVideo.value
        if (track == null) {
            upgradeToVideo()
            return
        }
        val on = !_cameraOn.value
        track.setEnabled(on)
        _cameraOn.value = on
    }

    fun switchCamera() {
        try {
            capturer?.switchCamera(object : CameraVideoCapturer.CameraSwitchHandler {
                override fun onCameraSwitchDone(isFrontCamera: Boolean) { _frontCamera.value = isFrontCamera }
                override fun onCameraSwitchError(errorDescription: String?) {
                    Log.w(TAG, "Changement de caméra impossible : $errorDescription")
                }
            })
        } catch (_: Exception) {}
    }

    /** Raccrocher (ou annuler si personne n'a encore répondu). */
    fun hangUp() {
        scope.launch {
            val status = if (isCaller && connectedAt == 0L && _state.value == State.RINGING) "cancelled" else "ended"
            finish(State.ENDED, remoteStatus = status)
        }
    }

    fun durationSeconds(): Int = if (connectedAt == 0L) 0 else ((System.currentTimeMillis() - connectedAt) / 1000L).toInt()

    @Synchronized
    private fun markFinished(): Boolean {
        if (finished) return false
        finished = true
        return true
    }

    private suspend fun finish(final: State, remoteStatus: String?) {
        if (!markFinished()) return
        CallForegroundService.stop(appContext, this)
        if (remoteStatus != null) {
            try {
                signaling.update(callId, JSONObject().put("status", remoteStatus).put("ended_at", System.currentTimeMillis()))
            } catch (_: Exception) {}
        }
        release()
        _state.value = final
        // Libérer l'EGL après un court délai pour laisser les vues vidéo se détacher proprement
        delay(1200)
        try { eglBase.release() } catch (_: Exception) {}
        scope.cancel()
    }

    private fun release() {
        stopRingback()
        _localVideo.value = null
        _remoteVideo.value = null
        try { capturer?.stopCapture() } catch (_: Exception) {}
        try { capturer?.dispose() } catch (_: Exception) {}
        try { videoSource?.dispose() } catch (_: Exception) {}
        try { textureHelper?.dispose() } catch (_: Exception) {}
        try { peer?.close() } catch (_: Exception) {}
        try { peer?.dispose() } catch (_: Exception) {}
        try { factory?.dispose() } catch (_: Exception) {}
        capturer = null; videoSource = null; textureHelper = null; peer = null; factory = null
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.clearCommunicationDevice()
            } else {
                @Suppress("DEPRECATION")
                audioManager.isSpeakerphoneOn = false
            }
            audioManager.mode = previousAudioMode
        } catch (_: Exception) {}
    }

    /** Ne raccroche plus quand la vue Compose disparaît : l'appel continue en arrière-plan façon WhatsApp. */
    fun disposeUi() {
        // intentionnellement vide
    }

    companion object {
        private const val TAG = "MikayalaCall"
        val END_STATUSES = setOf("ended", "declined", "cancelled", "missed")
        const val RING_TIMEOUT_MS = 45_000L
    }
}

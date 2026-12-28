package com.example.mikayala.util

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.util.Base64
import android.util.Log
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.ConnectionsClient
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

sealed class P2PState {
    object Idle : P2PState()
    object Searching : P2PState()
    data class Connecting(val step: String) : P2PState()
    data class Connected(val partnerName: String) : P2PState()
    data class Error(val message: String) : P2PState()
}

/** Description d'un média envoyé en direct. */
data class P2PMediaMeta(
    val messageId: String,
    val type: String,
    val content: String,
    val storagePath: String,
    val extension: String,
    val duration: Int,
    val createdAt: Long
)

/** Liaison directe entre les deux téléphones du couple (Bluetooth / Wi-Fi, sans Internet). */
object P2PSocketManager {
    private const val TAG = "P2PNearby"
    private const val SERVICE_ID = "com.mikayla.app.nearby.v1"
    private const val SEARCH_TIMEOUT_MS = 120_000L

    private data class Session(
        val coupleId: String,
        val myId: String,
        val partnerId: String,
        val myName: String
    ) {
        /** Un seul téléphone annonce, l'autre cherche : décidé par les identifiants, donc jamais de conflit. */
        val iAdvertise get() = myId < partnerId
        val tag: String get() = sha256("mikayla-nearby|$coupleId").take(20)
    }

    private val main = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _p2pState = MutableStateFlow<P2PState>(P2PState.Idle)
    val p2pState: StateFlow<P2PState> = _p2pState.asStateFlow()

    var isChatScreenActive: Boolean = false
    var onP2PMessageReceived: ((msgId: String, createdAt: Long, senderName: String, content: String) -> Unit)? = null
    var onP2PMediaReceived: ((meta: P2PMediaMeta, file: File) -> Unit)? = null
    var onP2PStatusUpdated: ((msgId: String, status: String) -> Unit)? = null
    var onP2PAllReadReceived: (() -> Unit)? = null
    var onP2PConnected: (() -> Unit)? = null

    private var app: Context? = null
    private var session: Session? = null
    private var endpointId: String? = null
    private var myNonce = ""
    private var verified = false
    private var timeoutJob: Job? = null
    private var restartJob: Job? = null
    private val incomingFiles = HashMap<Long, Payload>()
    private val incomingMetas = HashMap<Long, P2PMediaMeta>()
    private val completedFiles = HashSet<Long>()

    /** Fichiers envoyés : gardés en vie jusqu'à la fin du transfert. */
    private val outgoingFiles = HashMap<Long, Payload>()

    fun requiredPermissions(): Array<String> = when {
        Build.VERSION.SDK_INT >= 33 -> arrayOf(
            Manifest.permission.BLUETOOTH_ADVERTISE,
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.NEARBY_WIFI_DEVICES
        )
        Build.VERSION.SDK_INT >= 31 -> arrayOf(
            Manifest.permission.BLUETOOTH_ADVERTISE,
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        else -> arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
    }

    fun start(context: Context, coupleId: String, myId: String, partnerId: String, myName: String) {
        main.launch {
            stopInternal()
            app = context.applicationContext
            session = Session(coupleId, myId, partnerId, myName.ifBlank { "Mon amour" })
            search()
        }
    }

    fun stopAllConnections() {
        main.launch {
            stopInternal()
            _p2pState.value = P2PState.Idle
        }
    }

    private fun client(): ConnectionsClient? = app?.let { Nearby.getConnectionsClient(it) }

    private fun stopInternal() {
        timeoutJob?.cancel()
        restartJob?.cancel()
        client()?.run {
            stopAdvertising()
            stopDiscovery()
            stopAllEndpoints()
        }
        session = null
        resetLink()
    }

    private fun resetLink() {
        endpointId = null
        verified = false
        myNonce = ""
        incomingFiles.clear()
        incomingMetas.clear()
        completedFiles.clear()
        outgoingFiles.clear()
    }

    @SuppressLint("MissingPermission")
    private fun search() {
        val s = session ?: return
        val c = client() ?: return
        resetLink()
        c.stopAdvertising()
        c.stopDiscovery()
        _p2pState.value = P2PState.Searching
        val strategy = Strategy.P2P_POINT_TO_POINT
        val task = if (s.iAdvertise) {
            c.startAdvertising(
                s.tag,
                SERVICE_ID,
                lifecycle,
                AdvertisingOptions.Builder().setStrategy(strategy).build()
            )
        } else {
            c.startDiscovery(
                SERVICE_ID,
                discovery,
                DiscoveryOptions.Builder().setStrategy(strategy).build()
            )
        }
        task.addOnFailureListener { e ->
            Log.e(TAG, "Démarrage impossible", e)
            fail("Active le Bluetooth, le Wi-Fi et la localisation, puis réessaie. (${e.message})")
        }
        timeoutJob?.cancel()
        timeoutJob = main.launch {
            delay(SEARCH_TIMEOUT_MS)
            if (_p2pState.value !is P2PState.Connected) {
                fail("Partenaire introuvable. Ouvrez cet écran sur les deux téléphones et rapprochez-les.")
            }
        }
    }

    private fun fail(message: String) {
        stopInternal()
        _p2pState.value = P2PState.Error(message)
    }

    private fun retrySoon() {
        if (session == null) return
        restartJob?.cancel()
        restartJob = main.launch {
            delay(2_000)
            search()
        }
    }

    private val discovery = object : EndpointDiscoveryCallback() {
        @SuppressLint("MissingPermission")
        override fun onEndpointFound(id: String, info: DiscoveredEndpointInfo) {
            val s = session ?: return
            if (info.endpointName != s.tag || endpointId != null) return // un autre couple : ignoré
            endpointId = id
            _p2pState.value = P2PState.Connecting("Partenaire trouvé…")
            client()?.requestConnection(s.tag, id, lifecycle)?.addOnFailureListener { e ->
                Log.w(TAG, "requestConnection: ${e.message}")
                retrySoon()
            }
        }

        override fun onEndpointLost(id: String) {
            if (!verified && endpointId == id) endpointId = null
        }
    }

    private val lifecycle = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(id: String, info: ConnectionInfo) {
            val s = session
            if (s == null || info.endpointName != s.tag) {
                client()?.rejectConnection(id)
                return
            }
            endpointId = id
            _p2pState.value = P2PState.Connecting("Vérification…")
            client()?.acceptConnection(id, payloads)
        }

        override fun onConnectionResult(id: String, result: ConnectionResolution) {
            if (!result.status.isSuccess) {
                retrySoon()
                return
            }
            client()?.run {
                stopAdvertising()
                stopDiscovery()
            }
            endpointId = id
            // Chacun prouve qu'il connaît l'identifiant secret du couple
            myNonce = ByteArray(16).also { SecureRandom().nextBytes(it) }
                .let { Base64.encodeToString(it, Base64.NO_WRAP) }
            sendRaw(JSONObject().put("type", "hello").put("nonce", myNonce))
        }

        override fun onDisconnected(id: String) {
            Log.i(TAG, "Liaison coupée, nouvelle recherche")
            retrySoon()
        }
    }

    private val payloads = object : PayloadCallback() {
        override fun onPayloadReceived(id: String, payload: Payload) {
            when (payload.type) {
                Payload.Type.BYTES -> payload.asBytes()?.let { b ->
                    runCatching { handle(JSONObject(String(b, Charsets.UTF_8))) }
                        .onFailure { Log.w(TAG, "Message illisible : ${it.message}") }
                }
                Payload.Type.FILE -> if (verified) incomingFiles[payload.id] = payload
                else client()?.cancelPayload(payload.id)
            }
        }

        override fun onPayloadTransferUpdate(id: String, update: PayloadTransferUpdate) {
            val pid = update.payloadId
            when (update.status) {
                PayloadTransferUpdate.Status.SUCCESS -> {
                    outgoingFiles.remove(pid)
                    if (incomingFiles.containsKey(pid)) {
                        completedFiles.add(pid)
                        finishFile(pid)
                    }
                }
                PayloadTransferUpdate.Status.FAILURE, PayloadTransferUpdate.Status.CANCELED -> {
                    outgoingFiles.remove(pid)
                    incomingFiles.remove(pid)
                    incomingMetas.remove(pid)
                }
            }
        }
    }

    private fun handle(j: JSONObject) {
        val s = session ?: return
        when (j.optString("type")) {
            "hello" -> {
                sendRaw(
                    JSONObject().put("type", "proof").put("name", s.myName)
                        .put("mac", hmac(s.coupleId, j.optString("nonce") + "|" + s.myId))
                )
                return
            }
            "proof" -> {
                val expected = hmac(s.coupleId, "$myNonce|${s.partnerId}")
                if (myNonce.isBlank() || !MessageDigest.isEqual(
                        expected.toByteArray(),
                        j.optString("mac").toByteArray()
                    )
                ) {
                    fail("Ce téléphone n'est pas celui de ton/ta partenaire.")
                    return
                }
                timeoutJob?.cancel()
                verified = true
                _p2pState.value = P2PState.Connected(j.optString("name", "Partenaire"))
                // Laisse à l'autre téléphone le temps de vérifier à son tour
                main.launch {
                    delay(500)
                    if (verified) onP2PConnected?.invoke()
                }
                return
            }
        }
        if (!verified) return
        when (j.optString("type")) {
            "chat" -> {
                val id = j.getString("id")
                onP2PMessageReceived?.invoke(
                    id,
                    j.optLong("createdAt", System.currentTimeMillis()),
                    j.optString("sender"),
                    j.optString("content")
                )
                ack(id)
                if (!isChatScreenActive || !AppForeground.isResumed) app?.let {
                    NotificationHelper.showProximityMessageNotification(
                        context = it,
                        senderName = j.optString("sender"),
                        content = MessageTypeTag.decode(j.optString("content")).second,
                        isFile = false
                    )
                }
            }
            "media" -> {
                val pid = j.getLong("payloadId")
                incomingMetas[pid] = P2PMediaMeta(
                    j.getString("id"),
                    j.getString("mediaType"),
                    j.optString("content"),
                    j.optString("storagePath"),
                    j.optString("ext").filter { it.isLetterOrDigit() }.take(5),
                    j.optInt("duration"),
                    j.optLong("createdAt")
                )
                finishFile(pid)
            }
            "ack_delivered" -> onP2PStatusUpdated?.invoke(j.optString("msg_id"), "delivered")
            "ack_read" -> onP2PStatusUpdated?.invoke(j.optString("msg_id"), "read")
            "ack_read_all" -> onP2PAllReadReceived?.invoke()
        }
    }

    private fun ack(messageId: String) {
        val read = isChatScreenActive && AppForeground.isResumed
        sendRaw(JSONObject().put("type", if (read) "ack_read" else "ack_delivered").put("msg_id", messageId))
    }

    /** Copie le média reçu dès que la description ET le fichier complet sont là (l'ordre peut varier). */
    private fun finishFile(pid: Long) {
        if (pid !in completedFiles) return
        val meta = incomingMetas[pid] ?: return
        val source = incomingFiles[pid]?.asFile() ?: return
        val ctx = app ?: return
        if (!Regex("^[0-9a-fA-F-]{36}$").matches(meta.messageId)) return
        incomingMetas.remove(pid)
        incomingFiles.remove(pid)
        completedFiles.remove(pid)
        main.launch {
            val file = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = File(ctx.filesDir, "p2p_media").apply { mkdirs() }
                    val out = File(dir, "${meta.messageId}.${meta.extension}")
                    val uri = source.asUri()
                    val input = if (uri != null) ctx.contentResolver.openInputStream(uri)
                    else android.os.ParcelFileDescriptor.AutoCloseInputStream(source.asParcelFileDescriptor())
                    input!!.use { i -> out.outputStream().use { o -> i.copyTo(o) } }
                    if (uri != null) runCatching { ctx.contentResolver.delete(uri, null, null) }
                    out
                }.onFailure { Log.e(TAG, "Copie du média impossible", it) }.getOrNull()
            } ?: return@launch
            onP2PMediaReceived?.invoke(meta, file)
            ack(meta.messageId)
        }
    }

    fun sendMessageWithId(
        context: Context,
        msgId: String,
        text: String,
        createdAt: Long = System.currentTimeMillis()
    ) {
        main.launch {
            if (!verified || text.isBlank()) return@launch
            sendRaw(
                JSONObject().put("type", "chat").put("id", msgId).put("sender", session?.myName.orEmpty())
                    .put("content", text).put("createdAt", createdAt)
            )
        }
    }

    fun sendMedia(meta: P2PMediaMeta, file: File) {
        main.launch {
            val id = endpointId
            if (!verified || id == null || !file.exists()) return@launch
            val payload = runCatching { Payload.fromFile(file) }.getOrNull() ?: return@launch
            outgoingFiles[payload.id] = payload
            sendRaw(
                JSONObject().put("type", "media").put("payloadId", payload.id).put("id", meta.messageId)
                    .put("mediaType", meta.type).put("content", meta.content).put("storagePath", meta.storagePath)
                    .put("ext", meta.extension).put("duration", meta.duration).put("createdAt", meta.createdAt)
            )
            client()?.sendPayload(id, payload)
        }
    }

    fun sendReadAckAll() {
        main.launch { if (verified) sendRaw(JSONObject().put("type", "ack_read_all")) }
    }

    private fun sendRaw(json: JSONObject) {
        val id = endpointId ?: return
        client()?.sendPayload(id, Payload.fromBytes(json.toString().toByteArray(Charsets.UTF_8)))
            ?.addOnFailureListener { Log.w(TAG, "Envoi impossible : ${it.message}") }
    }

    private fun sha256(v: String) = MessageDigest.getInstance("SHA-256").digest(v.toByteArray())
        .joinToString("") { "%02x".format(it) }

    private fun hmac(key: String, data: String): String = Mac.getInstance("HmacSHA256").run {
        init(SecretKeySpec(key.toByteArray(), "HmacSHA256"))
        Base64.encodeToString(doFinal(data.toByteArray()), Base64.NO_WRAP)
    }
}

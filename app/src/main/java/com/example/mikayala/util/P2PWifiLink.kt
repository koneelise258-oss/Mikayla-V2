package com.example.mikayala.util

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Liaison locale « comme Xender » : le téléphone hôte crée lui-même un réseau Wi-Fi local
 * (Android 8+, sans Internet, sans réglage manuel) et met son nom + mot de passe dans le QR code.
 * Le téléphone qui scanne rejoint ce réseau automatiquement puis se connecte au socket de l'hôte.
 *
 * Android 7 comme hôte : la création automatique n'existe pas (API Android 8) ; il faut alors
 * activer le point d'accès à la main (l'adresse IP est maintenant détectée correctement).
 */
object P2PWifiLink {
    private const val TAG = "P2PWifiLink"
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    @Volatile private var reservation: WifiManager.LocalOnlyHotspotReservation? = null
    @Volatile private var boundCallback: ConnectivityManager.NetworkCallback? = null
    @Volatile private var connectivity: ConnectivityManager? = null

    fun canCreateHotspot(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O

    /** Permissions à demander avant createHotspot / joinNetwork. */
    fun requiredPermissions(): Array<String> = if (Build.VERSION.SDK_INT >= 33) {
        arrayOf("android.permission.NEARBY_WIFI_DEVICES", android.Manifest.permission.ACCESS_FINE_LOCATION)
    } else {
        arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION)
    }

    data class HotspotInfo(val ssid: String, val passphrase: String, val wpa3: Boolean)

    /** Crée le réseau local. onReady est appelé sur le fil principal. */
    @SuppressLint("MissingPermission")
    fun createHotspot(context: Context, onReady: (HotspotInfo) -> Unit, onError: (String) -> Unit) {
        if (!canCreateHotspot()) { onError("Création automatique disponible à partir d'Android 8"); return }
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            ?: run { onError("Wi-Fi indisponible"); return }
        stopHotspot()
        try {
            wm.startLocalOnlyHotspot(object : WifiManager.LocalOnlyHotspotCallback() {
                override fun onStarted(res: WifiManager.LocalOnlyHotspotReservation) {
                    reservation = res
                    val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        val cfg = res.softApConfiguration
                        @Suppress("DEPRECATION")
                        HotspotInfo(
                            ssid = (if (Build.VERSION.SDK_INT >= 33) cfg.wifiSsid?.toString() else cfg.ssid)
                                ?.removeSurrounding("\"").orEmpty(),
                            passphrase = cfg.passphrase.orEmpty(),
                            wpa3 = cfg.securityType == android.net.wifi.SoftApConfiguration.SECURITY_TYPE_WPA3_SAE
                        )
                    } else {
                        @Suppress("DEPRECATION")
                        val cfg = res.wifiConfiguration
                        @Suppress("DEPRECATION")
                        HotspotInfo(cfg?.SSID?.removeSurrounding("\"").orEmpty(), cfg?.preSharedKey?.removeSurrounding("\"").orEmpty(), false)
                    }
                    if (info.ssid.isBlank()) onError("Réseau créé mais nom illisible") else onReady(info)
                }

                override fun onFailed(reason: Int) {
                    onError(
                        when (reason) {
                            ERROR_TETHERING_DISALLOWED -> "Le téléphone interdit le point d'accès"
                            ERROR_INCOMPATIBLE_MODE -> "Désactivez le partage de connexion puis réessayez"
                            else -> "Impossible de créer le réseau local (code $reason). Activez la localisation et réessayez."
                        }
                    )
                }
            }, Handler(Looper.getMainLooper()))
        } catch (e: SecurityException) {
            onError("Autorisation de localisation / appareils à proximité requise")
        } catch (e: Exception) {
            onError("Création du réseau impossible : ${e.message}")
        }
    }

    fun stopHotspot() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try { reservation?.close() } catch (_: Exception) {}
        }
        reservation = null
    }

    fun isHotspotActive(): Boolean = reservation != null

    /** Rejoint le réseau de l'hôte puis appelle onJoined (fil quelconque). */
    @SuppressLint("MissingPermission")
    fun joinNetwork(context: Context, ssid: String, pass: String, wpa3: Boolean, onJoined: () -> Unit, onError: (String) -> Unit) {
        val app = context.applicationContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val spec = android.net.wifi.WifiNetworkSpecifier.Builder().setSsid(ssid).apply {
                if (pass.isNotBlank()) { if (wpa3) setWpa3Passphrase(pass) else setWpa2Passphrase(pass) }
            }.build()
            val request = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .setNetworkSpecifier(spec)
                .build()
            unbind()
            connectivity = cm
            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    // Le socket doit passer par CE réseau (sinon Android l'enverrait vers les données mobiles)
                    cm.bindProcessToNetwork(network)
                    onJoined()
                }
                override fun onUnavailable() { onError("Réseau « $ssid » introuvable ou refusé") }
            }
            boundCallback = cb
            try {
                cm.requestNetwork(request, cb, 30_000)
            } catch (e: Exception) {
                onError("Connexion au réseau impossible : ${e.message}")
            }
        } else {
            @Suppress("DEPRECATION")
            scope.launch {
                try {
                    val wm = app.getSystemService(Context.WIFI_SERVICE) as WifiManager
                    if (!wm.isWifiEnabled) wm.isWifiEnabled = true
                    val quoted = "\"$ssid\""
                    val conf = android.net.wifi.WifiConfiguration().apply {
                        SSID = quoted
                        if (pass.isNotBlank()) preSharedKey = "\"$pass\""
                        else allowedKeyManagement.set(android.net.wifi.WifiConfiguration.KeyMgmt.NONE)
                    }
                    val existing = try { wm.configuredNetworks?.firstOrNull { it.SSID == quoted } } catch (_: SecurityException) { null }
                    val id = existing?.networkId ?: wm.addNetwork(conf)
                    if (id == -1) { onError("Android refuse d'ajouter le réseau « $ssid »"); return@launch }
                    wm.disconnect()
                    wm.enableNetwork(id, true)
                    wm.reconnect()
                    repeat(40) {
                        delay(500)
                        val info = wm.connectionInfo
                        if (info != null && info.ssid == quoted && info.ipAddress != 0) {
                            delay(800)
                            onJoined()
                            return@launch
                        }
                    }
                    onError("Connexion au réseau « $ssid » trop longue. Connectez-vous à la main puis scannez à nouveau.")
                } catch (e: Exception) {
                    onError("Connexion Wi-Fi impossible : ${e.message}")
                }
            }
        }
    }

    /** Rend Internet à l'application (fin de la liaison locale). */
    fun unbind() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val cm = connectivity ?: return
            try { cm.bindProcessToNetwork(null) } catch (_: Exception) {}
            boundCallback?.let { try { cm.unregisterNetworkCallback(it) } catch (_: Exception) {} }
            boundCallback = null
        }
    }

    fun log(msg: String) = Log.d(TAG, msg)
}

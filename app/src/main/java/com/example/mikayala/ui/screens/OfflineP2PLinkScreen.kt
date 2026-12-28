package com.example.mikayala.ui.screens

import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.mikayala.data.repository.MikayalaRepository
import com.example.mikayala.theme.MikayalaColors
import com.example.mikayala.util.P2PSocketManager
import com.example.mikayala.util.P2PState

/**
 * Liaison directe sans Internet entre les deux téléphones du couple (Google Nearby Connections).
 * Le bouton Retour ne coupe PAS la liaison : seul « Se déconnecter » l'arrête.
 */
@Composable
fun OfflineP2PLinkScreen(
    repository: MikayalaRepository,
    onBack: () -> Unit,
    onOpenChat: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val c = MikayalaColors
    val p2pState by P2PSocketManager.p2pState.collectAsStateWithLifecycle()

    var statusHint by remember { mutableStateOf<String?>(null) }
    var permissionDeniedForever by remember { mutableStateOf(false) }

    BackHandler { onBack() }

    fun missingPermissions(): List<String> =
        P2PSocketManager.requiredPermissions().filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }

    fun checkRadiosMessage(): String? {
        val bt = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        if (bt?.adapter?.isEnabled == false) {
            return "Activez le Bluetooth sur ce téléphone, puis réessayez."
        }
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        if (wifi?.isWifiEnabled == false) {
            return "Activez le Wi-Fi (pas besoin de vous connecter à un réseau), puis réessayez."
        }
        if (Build.VERSION.SDK_INT <= 32) {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            val locOn = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                lm?.isLocationEnabled == true
            } else {
                @Suppress("DEPRECATION")
                lm?.isProviderEnabled(LocationManager.GPS_PROVIDER) == true ||
                    lm?.isProviderEnabled(LocationManager.NETWORK_PROVIDER) == true
            }
            if (!locOn) {
                return "Sur Android 12 et moins, activez la localisation pour trouver votre partenaire."
            }
        }
        return null
    }

    fun beginConnection() {
        statusHint = null
        val radioIssue = checkRadiosMessage()
        if (radioIssue != null) {
            statusHint = radioIssue
            return
        }
        val started = repository.startNearbyLink()
        if (!started) {
            statusHint = "Votre couple doit d'abord être jumelé pour utiliser la liaison sans Internet."
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants.values.all { it }) {
            permissionDeniedForever = false
            beginConnection()
        } else {
            permissionDeniedForever = true
            statusHint = "Autorisez les permissions Bluetooth / appareils à proximité pour connecter vos deux téléphones."
        }
    }

    fun onConnectClicked() {
        val missing = missingPermissions()
        if (missing.isNotEmpty()) {
            permissionLauncher.launch(missing.toTypedArray())
        } else {
            beginConnection()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(c.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // En-tête
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Retour",
                    tint = c.textPrimary
                )
            }
            Spacer(Modifier.width(4.dp))
            Text(
                text = "Liaison sans Internet",
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = c.textPrimary
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier.widthIn(max = 460.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(Modifier.height(16.dp))

                // Illustration : deux téléphones et un cœur (animation uniquement pendant la recherche)
                val isSearching = p2pState is P2PState.Searching || p2pState is P2PState.Connecting
                PairIllustration(isActive = isSearching, isConnected = p2pState is P2PState.Connected)

                Spacer(Modifier.height(24.dp))

                val stateTitle = when (val st = p2pState) {
                    is P2PState.Idle -> "Discutez même sans Internet"
                    is P2PState.Searching -> "Recherche de votre partenaire…"
                    is P2PState.Connecting -> st.step
                    is P2PState.Connected -> "Connecté à ${st.partnerName}"
                    is P2PState.Error -> "Connexion impossible"
                }

                val stateSubtitle = when (val st = p2pState) {
                    is P2PState.Idle -> "Ouvrez cet écran sur les deux téléphones, rapprochez-les et appuyez sur « Se connecter »."
                    is P2PState.Searching -> "Gardez les deux téléphones proches et l'application ouverte."
                    is P2PState.Connecting -> "Vérification sécurisée de votre couple…"
                    is P2PState.Connected -> "Vos messages, stickers, photos et vocaux passent en direct. Revenir au chat ne coupe pas la liaison."
                    is P2PState.Error -> st.message
                }

                Text(
                    text = stateTitle,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (p2pState is P2PState.Connected) c.secondary
                    else if (p2pState is P2PState.Error) c.danger
                    else c.textPrimary,
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(10.dp))

                Text(
                    text = stateSubtitle,
                    fontSize = 14.sp,
                    color = c.textSecondary,
                    textAlign = TextAlign.Center,
                    lineHeight = 20.sp
                )

                if (statusHint != null) {
                    Spacer(Modifier.height(14.dp))
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = c.danger.copy(alpha = 0.12f),
                        border = BorderStroke(0.5.dp, c.danger.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = c.danger)
                            Text(statusHint.orEmpty(), fontSize = 13.sp, color = c.textPrimary)
                        }
                    }
                }

                Spacer(Modifier.height(26.dp))

                when (p2pState) {
                    is P2PState.Connected -> {
                        if (onOpenChat != null) {
                            Button(
                                onClick = onOpenChat,
                                colors = ButtonDefaults.buttonColors(containerColor = c.secondary),
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp)
                                    .testTag("p2p_open_chat_button")
                            ) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Ouvrir la discussion", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Spacer(Modifier.height(12.dp))
                        }
                        OutlinedButton(
                            onClick = { P2PSocketManager.stopAllConnections() },
                            shape = RoundedCornerShape(18.dp),
                            border = BorderStroke(1.dp, c.danger.copy(alpha = 0.6f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = c.danger),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("p2p_disconnect_button")
                        ) {
                            Text("Se déconnecter", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    is P2PState.Searching, is P2PState.Connecting -> {
                        CircularProgressIndicator(color = c.accent, modifier = Modifier.size(36.dp))
                        Spacer(Modifier.height(18.dp))
                        OutlinedButton(
                            onClick = { P2PSocketManager.stopAllConnections() },
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                        ) {
                            Text("Annuler", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = c.textPrimary)
                        }
                    }
                    is P2PState.Error -> {
                        Button(
                            onClick = { onConnectClicked() },
                            colors = ButtonDefaults.buttonColors(containerColor = c.accent),
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("p2p_retry_button")
                        ) {
                            Text("Réessayer", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                        }
                    }
                    is P2PState.Idle -> {
                        Button(
                            onClick = { onConnectClicked() },
                            colors = ButtonDefaults.buttonColors(containerColor = c.accent),
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("p2p_connect_button")
                        ) {
                            Text("Se connecter", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                        }
                    }
                }

                if (permissionDeniedForever) {
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = {
                            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.fromParts("package", context.packageName, null)
                            }
                            context.startActivity(intent)
                        },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp)
                    ) {
                        Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Ouvrir les réglages", fontSize = 14.sp)
                    }
                }

                Spacer(Modifier.height(28.dp))

                // Pré-requis et limites affichés clairement
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = c.surfaceElevated,
                    border = BorderStroke(0.5.dp, c.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "À savoir",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = c.textPrimary
                        )
                        InfoLine(Icons.Rounded.Bluetooth, "Bluetooth et Wi-Fi activés sur les deux téléphones.")
                        InfoLine(Icons.Rounded.Wifi, "Aucun réseau Wi-Fi ni forfait mobile nécessaire.")
                        if (Build.VERSION.SDK_INT <= 32) {
                            InfoLine(Icons.Rounded.LocationOn, "Localisation activée (requis par Android 12 et moins).")
                        }
                        Text(
                            text = "Les deux applications doivent rester ouvertes et les téléphones proches (quelques mètres). Les services Google Play sont nécessaires.",
                            fontSize = 12.sp,
                            color = c.textMuted,
                            lineHeight = 17.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoLine(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    val c = MikayalaColors
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(icon, contentDescription = null, tint = c.secondary, modifier = Modifier.size(18.dp))
        Text(text, fontSize = 13.sp, color = c.textSecondary)
    }
}

@Composable
private fun PairIllustration(isActive: Boolean, isConnected: Boolean) {
    val c = MikayalaColors
    val heartScale = if (isActive) {
        val t = rememberInfiniteTransition(label = "p2p_heart")
        t.animateFloat(
            initialValue = 0.9f,
            targetValue = 1.15f,
            animationSpec = infiniteRepeatable(tween(750, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "scale"
        ).value
    } else 1f

    val bgBrush = if (isConnected) {
        Brush.linearGradient(listOf(c.secondary.copy(alpha = 0.25f), c.accent.copy(alpha = 0.22f)))
    } else {
        Brush.linearGradient(listOf(c.accentSoft, c.secondarySoft))
    }

    Surface(
        shape = RoundedCornerShape(32.dp),
        color = Color.Transparent,
        border = BorderStroke(1.dp, if (isConnected) c.secondary.copy(alpha = 0.5f) else c.border),
        modifier = Modifier
            .background(bgBrush, RoundedCornerShape(32.dp))
            .padding(horizontal = 36.dp, vertical = 26.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.PhoneAndroid,
                contentDescription = "Votre téléphone",
                tint = c.accent,
                modifier = Modifier.size(48.dp)
            )
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .graphicsLayer {
                        scaleX = heartScale
                        scaleY = heartScale
                    }
                    .clip(CircleShape)
                    .background(if (isConnected) c.secondary else c.accent),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Favorite,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
            Icon(
                imageVector = Icons.Rounded.PhoneAndroid,
                contentDescription = "Téléphone du partenaire",
                tint = if (isConnected) c.secondary else c.textSecondary,
                modifier = Modifier.size(48.dp)
            )
        }
    }
}

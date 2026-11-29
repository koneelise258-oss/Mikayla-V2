package com.example.mikayala.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Écran d'appel HONNÊTE.
 * Mikayala gère la signalisation (sonnerie, décrocher, refuser, annuler, appel manqué, historique)
 * mais pas encore le transport audio/vidéo (WebRTC non intégré) : l'écran le dit clairement.
 *
 * phase : "incoming" (ça sonne chez moi), "outgoing" (ça sonne chez le partenaire), "connected".
 */
@Composable
fun ActiveCallOverlay(
    partnerName: String = "Mon partenaire",
    partnerAvatarUrl: String = "",
    isVideo: Boolean = true,
    phase: String = "outgoing",
    connectedSinceMs: Long? = null,
    onAccept: () -> Unit = {},
    onDecline: () -> Unit = {},
    onHangUp: () -> Unit
) {
    val bg = Color(0xFF1B1A1E)
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(connectedSinceMs) {
        while (connectedSinceMs != null) {
            nowMs = System.currentTimeMillis()
            kotlinx.coroutines.delay(1000)
        }
    }
    val elapsed = connectedSinceMs?.let { ((nowMs - it).coerceAtLeast(0L) / 1000L).toInt() } ?: 0
    val kind = if (isVideo) "Appel vidéo" else "Appel vocal"
    val subtitle = when (phase) {
        "incoming" -> "$kind entrant…"
        "connected" -> "%s · %02d:%02d".format(kind, elapsed / 60, elapsed % 60)
        else -> "$kind · ça sonne chez votre partenaire…"
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bg)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(24.dp)
        ) {
            Box(
                modifier = Modifier.size(112.dp).clip(CircleShape).background(Color(0xFF3A2C30)),
                contentAlignment = Alignment.Center
            ) {
                if (partnerAvatarUrl.isNotBlank()) {
                    coil.compose.AsyncImage(
                        model = partnerAvatarUrl,
                        contentDescription = null,
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(Icons.Rounded.Person, contentDescription = null, tint = Color(0xFFE6A3AD), modifier = Modifier.size(56.dp))
                }
            }
            Spacer(Modifier.height(20.dp))
            Text(partnerName, fontSize = 26.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFEEEAE5))
            Spacer(Modifier.height(6.dp))
            Text(text = subtitle, fontSize = 15.sp, color = Color(0xFFADA7A1))
            Spacer(Modifier.height(28.dp))
            Surface(shape = RoundedCornerShape(14.dp), color = Color(0xFF26252A), modifier = Modifier.widthIn(max = 340.dp)) {
                Text(
                    text = "Le son et la vidéo des appels ne sont pas encore disponibles dans Mikayala. " +
                        "La sonnerie, la réponse, l'appel manqué et l'historique fonctionnent.",
                    fontSize = 13.sp,
                    color = Color(0xFFADA7A1),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(14.dp)
                )
            }
            Spacer(Modifier.height(48.dp))
            if (phase == "incoming") {
                Row(horizontalArrangement = Arrangement.spacedBy(56.dp)) {
                    CallRoundButton(Icons.Rounded.CallEnd, "Refuser", Color(0xFFC4605C), onDecline)
                    CallRoundButton(Icons.Rounded.Call, "Décrocher", Color(0xFF3FA66B), onAccept)
                }
            } else {
                CallRoundButton(Icons.Rounded.CallEnd, "Raccrocher", Color(0xFFC4605C), onHangUp)
            }
        }
    }
}

@Composable
private fun CallRoundButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, color: Color, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(
            onClick = onClick,
            modifier = Modifier.size(72.dp).clip(CircleShape).background(color)
        ) {
            Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(32.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(label, fontSize = 13.sp, color = Color(0xFFADA7A1))
    }
}

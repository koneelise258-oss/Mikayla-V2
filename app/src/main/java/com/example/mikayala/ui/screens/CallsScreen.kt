package com.example.mikayala.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMade
import androidx.compose.material.icons.automirrored.rounded.CallMissed
import androidx.compose.material.icons.automirrored.rounded.CallReceived
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.mikayala.data.model.CallLogEntity
import com.example.mikayala.data.repository.MikayalaRepository
import com.example.mikayala.theme.*
import com.example.mikayala.ui.components.AppleMotion
import com.example.mikayala.ui.icons.AppleSvgIcons
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun CallsScreen(
    repository: MikayalaRepository,
    onStartCall: (isVideo: Boolean) -> Unit
) {
    val callLogs by repository.allCallLogs.collectAsStateWithLifecycle()
    val dateFormat = remember { SimpleDateFormat("dd MMM, HH:mm", Locale.FRANCE) }
    val callsSettings by repository.userSettings.collectAsStateWithLifecycle()
    val palette = MikayalaColors
    var activeFilter by remember { mutableStateOf("all") }
    var pendingRecallVideo by remember { mutableStateOf<Boolean?>(null) }

    val filteredLogs = remember(callLogs, activeFilter) {
        when (activeFilter) {
            "missed" -> callLogs.filter { it.isMissed }
            "video" -> callLogs.filter { it.isVideo }
            "audio" -> callLogs.filter { !it.isVideo }
            else -> callLogs
        }
    }
    val groupedLogs = remember(filteredLogs) {
        val out = mutableListOf<GroupedCallLog>()
        filteredLogs.forEach { log ->
            val key = "${log.isVideo}|${log.isIncoming}|${log.isMissed}|${log.status}"
            val last = out.lastOrNull()
            if (last != null && last.groupKey == key) {
                out[out.lastIndex] = last.copy(count = last.count + 1)
            } else {
                out.add(GroupedCallLog(groupKey = key, latest = log, count = 1))
            }
        }
        out
    }

    pendingRecallVideo?.let { isVideo ->
        AlertDialog(
            onDismissRequest = { pendingRecallVideo = null },
            containerColor = palette.modal,
            title = { Text("Rappeler ?", color = palette.textPrimary) },
            text = { Text(if (isVideo) "Lancer un appel vidéo ?" else "Lancer un appel audio ?", color = palette.textSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    pendingRecallVideo = null
                    onStartCall(isVideo)
                }) { Text("Appeler", color = palette.accent, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { pendingRecallVideo = null }) { Text("Annuler", color = palette.textSecondary) }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .wrapContentWidth(Alignment.CenterHorizontally)
            .widthIn(max = Spacing.maxContentWidth)
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(12.dp))

        // iOS 18 Direct Quick Call Card
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = palette.surface,
            border = BorderStroke(0.5.dp, palette.borderStrong),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(palette.accentSoft)
                            .border(1.5.dp, palette.secondary.copy(alpha = 0.6f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        com.example.mikayala.ui.components.ProfileAvatar(
                            url = callsSettings.partnerAvatarUrl,
                            contentDescription = "Photo de votre partenaire",
                            tint = palette.accent,
                            iconSize = 26.dp,
                            fallbackIcon = AppleSvgIcons.Person,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Column {
                        Text(
                            text = callsSettings.partnerNickname.ifBlank { "Votre partenaire" },
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textPrimary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Appels audio et vidéo chiffrés",
                            fontSize = 12.sp,
                            color = palette.secondary
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconButton(
                        onClick = { onStartCall(false) },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(palette.accentSoft)
                            .testTag("calls_hero_audio")
                    ) {
                        Icon(
                            imageVector = AppleSvgIcons.Phone,
                            contentDescription = "Appel Audio",
                            tint = palette.accent,
                            modifier = Modifier.size(21.dp)
                        )
                    }

                    IconButton(
                        onClick = { onStartCall(true) },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(palette.secondary)
                            .testTag("calls_hero_video")
                    ) {
                        Icon(
                            imageVector = AppleSvgIcons.Video,
                            contentDescription = "Appel Vidéo",
                            tint = Color.White,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // iOS 18 Segmented Control for call filters
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = palette.surfaceSunken,
            border = BorderStroke(0.5.dp, palette.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf(
                    "all" to "Tous",
                    "missed" to "Manqués",
                    "video" to "Vidéo",
                    "audio" to "Audio"
                ).forEach { (key, label) ->
                    val selected = activeFilter == key
                    val segBg by animateColorAsState(
                        targetValue = if (selected) palette.surfaceElevated else Color.Transparent,
                        animationSpec = tween(180),
                        label = "calls_seg_bg_$key"
                    )
                    val segScale by animateFloatAsState(
                        targetValue = if (selected) 1f else 0.96f,
                        animationSpec = AppleMotion.bouncySpring(),
                        label = "calls_seg_scale_$key"
                    )
                    Surface(
                        onClick = { activeFilter = key },
                        shape = RoundedCornerShape(12.dp),
                        color = segBg,
                        border = if (selected) BorderStroke(0.5.dp, palette.borderStrong) else null,
                        shadowElevation = if (selected) 2.dp else 0.dp,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 34.dp)
                            .graphicsLayer {
                                scaleX = segScale
                                scaleY = segScale
                            }
                            .testTag("calls_filter_$key")
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (selected) palette.textPrimary else palette.textSecondary
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        var confirmClear by remember { mutableStateOf(false) }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "RÉCENTS",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.8.sp,
                color = palette.textMuted,
                modifier = Modifier.weight(1f)
            )
            if (callLogs.isNotEmpty()) {
                Text(
                    text = "Effacer",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.accent,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { confirmClear = true }.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
        if (confirmClear) {
            AlertDialog(
                onDismissRequest = { confirmClear = false },
                title = { Text("Effacer l'historique ?") },
                text = { Text("La liste des appels sera vidée sur ce téléphone uniquement.") },
                confirmButton = {
                    TextButton(onClick = { repository.clearCallLogs(); confirmClear = false }) { Text("Effacer", color = palette.danger) }
                },
                dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Annuler") } }
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (filteredLogs.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                com.example.mikayala.ui.components.SoftEmptyState(
                    icon = AppleSvgIcons.Phone,
                    title = if (activeFilter == "all") "Aucun appel pour le moment" else "Aucun appel dans ce filtre",
                    message = "Vos appels audio et vidéo avec votre partenaire s'afficheront ici."
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 8.dp)
            ) {
                items(groupedLogs, key = { it.latest.id }) { grouped ->
                    CallLogItem(
                        log = grouped.latest,
                        count = grouped.count,
                        timeFormatted = friendlyCallTime(grouped.latest.timestamp, dateFormat),
                        onCallBack = { isVideo -> pendingRecallVideo = isVideo }
                    )
                }
            }
        }
    }
}

private data class GroupedCallLog(
    val groupKey: String,
    val latest: CallLogEntity,
    val count: Int
)

@Composable
private fun CallLogItem(
    log: CallLogEntity,
    count: Int = 1,
    timeFormatted: String,
    onCallBack: (isVideo: Boolean) -> Unit
) {
    val palette = MikayalaColors
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = palette.surface,
        border = BorderStroke(0.8.dp, palette.border),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable { onCallBack(log.isVideo) }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                log.isMissed -> palette.danger.copy(alpha = 0.16f)
                                log.isIncoming -> palette.secondarySoft
                                else -> palette.accentSoft
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (log.isMissed) {
                            Icons.AutoMirrored.Rounded.CallMissed
                        } else if (log.isIncoming) {
                            Icons.AutoMirrored.Rounded.CallReceived
                        } else {
                            Icons.AutoMirrored.Rounded.CallMade
                        },
                        contentDescription = null,
                        tint = if (log.isMissed) palette.danger else if (log.isIncoming) palette.secondary else palette.accent,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column {
                    val countSuffix = if (count > 1) " ($count)" else ""
                    Text(
                        text = (if (log.isVideo) "Appel vidéo" else "Appel vocal") + countSuffix,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (log.isMissed) palette.danger else palette.textPrimary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = when {
                            log.isMissed -> "Appel manqué$countSuffix • $timeFormatted"
                            log.status == "declined" -> (if (log.isIncoming) "Refusé • " else "Refusé par votre partenaire • ") + timeFormatted
                            log.status == "no_answer" || log.status == "cancelled" -> "Sans réponse • $timeFormatted"
                            log.status == "failed" -> "Connexion impossible • $timeFormatted"
                            // Un appel resté « en cours » (appli fermée pendant l'appel) n'est plus affiché comme actif
                            log.status == "ringing" && System.currentTimeMillis() - log.timestamp < 2 * 60_000L -> "Appel en cours… • $timeFormatted"
                            log.status == "ringing" -> "Sans réponse • $timeFormatted"
                            log.durationSeconds > 0 -> "${formatCallDuration(log.durationSeconds)} • $timeFormatted"
                            else -> (if (log.isIncoming) "Appel reçu • " else "Appel émis • ") + timeFormatted
                        },
                        fontSize = 12.sp,
                        color = if (log.isMissed) palette.danger else palette.textSecondary
                    )
                }
            }

            IconButton(
                onClick = { onCallBack(log.isVideo) },
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = if (log.isVideo) AppleSvgIcons.Video else AppleSvgIcons.Phone,
                    contentDescription = "Rappeler",
                    tint = if (log.isVideo) palette.secondary else palette.accent,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}


/** « Aujourd'hui, 14:32 », « Hier, 09:10 », sinon « 28 nov., 21:05 ». */
private fun friendlyCallTime(timestamp: Long, fallback: SimpleDateFormat): String {
    val cal = Calendar.getInstance().apply { timeInMillis = timestamp }
    val today = Calendar.getInstance()
    val hour = SimpleDateFormat("HH:mm", Locale.FRANCE).format(Date(timestamp))
    val sameYear = cal.get(Calendar.YEAR) == today.get(Calendar.YEAR)
    val dayDiff = today.get(Calendar.DAY_OF_YEAR) - cal.get(Calendar.DAY_OF_YEAR)
    return when {
        sameYear && dayDiff == 0 -> "Aujourd'hui, $hour"
        sameYear && dayDiff == 1 -> "Hier, $hour"
        else -> fallback.format(Date(timestamp))
    }
}

/** 45 s · 3 min 05 s · 1 h 02 min */
private fun formatCallDuration(totalSeconds: Int): String {
    val h = totalSeconds / 3600
    val m = (totalSeconds % 3600) / 60
    val s = totalSeconds % 60
    return when {
        h > 0 -> "$h h %02d min".format(m)
        m > 0 -> "$m min %02d s".format(s)
        else -> "$s s"
    }
}

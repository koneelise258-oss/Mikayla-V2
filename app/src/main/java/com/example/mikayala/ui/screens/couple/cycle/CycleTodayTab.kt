package com.example.mikayala.ui.screens.couple.cycle

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Healing
import androidx.compose.material.icons.rounded.Hotel
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.LocalFlorist
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material.icons.rounded.SentimentSatisfied
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Spa
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mikayala.data.model.CycleDailyLogEntity
import com.example.mikayala.data.model.MenstrualCycleInfo
import com.example.mikayala.util.CycleDay
import com.example.mikayala.util.CycleMath
import com.example.mikayala.util.CyclePhase
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private data class QuickFeelingOption(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val isSymptom: Boolean
)

private val QUICK_FEELINGS = listOf(
    QuickFeelingOption("Bien", "Bien", Icons.Rounded.SentimentSatisfied, false),
    QuickFeelingOption("Crampes", "Crampes", Icons.Rounded.Healing, true),
    QuickFeelingOption("Énergie", "Énergie", Icons.Rounded.Bolt, false),
    QuickFeelingOption("Fatigue", "Fatigue", Icons.Rounded.Hotel, true),
    QuickFeelingOption("Autre", "Autre", Icons.Rounded.AutoAwesome, false)
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CycleTodayTab(
    cycleInfo: MenstrualCycleInfo,
    today: CycleDay,
    readOnly: Boolean,
    needsOwnerChoice: Boolean,
    onChooseMe: () -> Unit,
    onChoosePartner: () -> Unit,
    onOpenSettings: () -> Unit,
    onToggleQuickFeeling: (label: String, isSymptom: Boolean) -> Unit,
    onOpenLogToday: () -> Unit,
    onStartPeriodClick: () -> Unit,
    onOpenNeedYou: () -> Unit
) {
    val p = LocalCyclePalette.current
    val context = LocalContext.current
    val length = cycleInfo.cycleLengthDays.coerceIn(18, 60)
    val period = cycleInfo.periodDurationDays.coerceIn(2, 12)
    val todayKey = remember { cycleDateKey(System.currentTimeMillis()) }
    val todayLog = cycleInfo.dailyLogs[todayKey] ?: CycleDailyLogEntity(dateKey = todayKey)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(bottom = 36.dp)
    ) {
        if (needsOwnerChoice) {
            item {
                CycleOwnerPromptCard(
                    onChooseMe = onChooseMe,
                    onChoosePartner = onChoosePartner
                )
            }
        }

        if (!cycleInfo.isConfigured) {
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = p.card,
                    border = BorderStroke(1.dp, p.line),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(p.soft),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Spa, contentDescription = null, tint = p.accent, modifier = Modifier.size(26.dp))
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = if (readOnly) "Cycle non encore partagé" else "Commence ton suivi",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = p.text
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = if (readOnly) {
                                "Ton ou ta partenaire n'a pas encore configuré son suivi. Dès qu'il sera enregistré, la phase et les dates apparaîtront ici."
                            } else {
                                "La phase et les dates sont partagées avec ton ou ta partenaire. Tes symptômes et tes notes restent privés, sauf si tu actives le partage."
                            },
                            fontSize = 13.sp,
                            color = p.muted,
                            textAlign = TextAlign.Center
                        )
                        if (!readOnly) {
                            Spacer(Modifier.height(16.dp))
                            Button(
                                onClick = onOpenSettings,
                                colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Renseigner mon cycle", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
            return@LazyColumn
        }

        // 1. Titre + bouton réglages + semaine en cours (lundi -> dimanche)
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = p.card,
                border = BorderStroke(1.dp, p.line),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (readOnly) "Cycle partagé" else "Mon cycle",
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                color = p.text
                            )
                            Text(
                                text = if (readOnly) "Lecture seule · estimations" else "Suivi et estimations",
                                fontSize = 12.sp,
                                color = p.muted
                            )
                        }
                        IconButton(
                            onClick = onOpenSettings,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(p.soft)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = "Paramètres du cycle",
                                tint = p.accent,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    CurrentWeekStrip(cycleInfo = cycleInfo)
                }
            }
        }

        // 2. Le cercle
        item {
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = p.card,
                border = BorderStroke(1.dp, p.line),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 22.dp, horizontal = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val pillText = when {
                        today.lateDays > 0 -> "Règles attendues depuis ${today.lateDays} j"
                        today.daysToOvulation in 1..6 -> "Ovulation dans ${today.daysToOvulation} jour" + if (today.daysToOvulation > 1) "s" else ""
                        today.daysToOvulation == 0 -> "Ovulation estimée aujourd'hui"
                        else -> "Règles dans ${today.daysToPeriod} jour" + if (today.daysToPeriod > 1) "s" else ""
                    }
                    CycleRing(today = today, length = length, period = period) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        ) {
                            Text(
                                text = today.phase.label,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = p.accent,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = "Jour ${today.day}",
                                fontSize = 38.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = p.text
                            )
                            Text(
                                text = "sur $length jours",
                                fontSize = 12.sp,
                                color = p.muted
                            )
                            Spacer(Modifier.height(6.dp))
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = p.soft,
                                border = BorderStroke(0.5.dp, p.line)
                            ) {
                                Text(
                                    text = pillText,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = p.accent,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }

                    if (today.lateDays > 0) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = if (today.lateDays > 10) {
                                "Règles attendues depuis ${today.lateDays} jours. Mets à jour la date de tes dernières règles."
                            } else {
                                "Règles attendues depuis ${today.lateDays} jour" + if (today.lateDays > 1) "s" else ""
                            },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = p.period,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }

        // 3. Deux cartes : Prochaines règles & Ovulation estimée
        item {
            val nextOvuMs = remember(cycleInfo.lastPeriodStartDate, length, today.day) {
                val baseStart = CycleMath.epochDay(cycleInfo.lastPeriodStartDate)
                val ovuDayNum = CycleMath.ovulationDay(length)
                val targetEpochDay = if (today.day <= ovuDayNum) {
                    baseStart + (ovuDayNum - 1)
                } else {
                    baseStart + length + (ovuDayNum - 1)
                }
                targetEpochDay * 86_400_000L + 43_200_000L
            }
            val nextPeriodValue = when {
                today.lateDays > 0 -> "Attendues (+${today.lateDays} j)"
                today.daysToPeriod == 1 -> "Dans 1 jour"
                else -> "Dans ${today.daysToPeriod} jours"
            }
            val ovuFormatted = remember(nextOvuMs) { formatFrenchDayMonth(nextOvuMs) }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = p.card,
                    border = BorderStroke(1.dp, p.line),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(text = "Prochaines règles", fontSize = 12.sp, color = p.muted)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = nextPeriodValue,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = p.period
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = p.card,
                    border = BorderStroke(1.dp, p.line),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(text = "Ovulation estimée", fontSize = 12.sp, color = p.muted)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = ovuFormatted,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = p.ovulation
                        )
                    }
                }
            }
        }

        // 4. « Comment tu te sens ? » + résumé du jour
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = p.card,
                border = BorderStroke(1.dp, p.line),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = if (readOnly) "Ressentis du jour" else "Comment tu te sens ?",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.text
                    )
                    Spacer(Modifier.height(10.dp))

                    if (!readOnly) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            QUICK_FEELINGS.forEach { opt ->
                                val active = if (opt.isSymptom) {
                                    todayLog.symptoms.any { normalizeCycleTag(it) == normalizeCycleTag(opt.label) }
                                } else {
                                    todayLog.moods.any { normalizeCycleTag(it) == normalizeCycleTag(opt.label) }
                                }
                                Surface(
                                    onClick = { onToggleQuickFeeling(opt.label, opt.isSymptom) },
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (active) p.accent else p.soft,
                                    border = BorderStroke(1.dp, if (active) p.accent else p.line),
                                    modifier = Modifier.heightIn(min = 44.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = opt.icon,
                                            contentDescription = null,
                                            tint = if (active) p.onAccent else p.accent,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = opt.label,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (active) p.onAccent else p.text
                                        )
                                    }
                                }
                            }
                        }
                    } else if (cycleInfo.shareMode != "all" && todayLog.isEmpty()) {
                        Text(
                            text = "Les symptômes et les notes restent privés sauf si le partage complet est activé.",
                            fontSize = 13.sp,
                            color = p.muted
                        )
                    }

                    if (!todayLog.isEmpty()) {
                        if (!readOnly) Spacer(Modifier.height(12.dp))
                        CycleDailyLogSummary(log = todayLog)
                    } else if (!readOnly) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "Appuie sur un ressenti ou utilise « Noter ma journée » pour tout consigner.",
                            fontSize = 12.sp,
                            color = p.muted
                        )
                    }
                }
            }
        }

        // 5. Bouton plein « Noter ma journée »
        if (!readOnly) {
            item {
                Button(
                    onClick = onOpenLogToday,
                    colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                ) {
                    Icon(Icons.Rounded.EditNote, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Noter ma journée", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // 6. Bouton « Mes règles ont commencé » (fin de cycle ou retard)
        if (!readOnly && (today.daysToPeriod <= 5 || today.lateDays > 0)) {
            item {
                Surface(
                    onClick = onStartPeriodClick,
                    shape = RoundedCornerShape(16.dp),
                    color = p.period.copy(alpha = if (p.isDark) 0.2f else 0.12f),
                    border = BorderStroke(1.dp, p.period.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 13.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.WaterDrop, contentDescription = null, tint = p.period, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Mes règles ont commencé",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = p.period
                        )
                    }
                }
            }
        }

        // 7. Bouton contour « J'ai besoin de toi »
        item {
            OutlinedButton(
                onClick = onOpenNeedYou,
                border = BorderStroke(1.2.dp, p.accent),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = p.accent),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Icon(Icons.Rounded.FavoriteBorder, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("J'ai besoin de toi", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        // 8. Conseils du moment + avertissement obligatoire
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = p.card,
                border = BorderStroke(1.dp, p.line),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(p.soft),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Lightbulb, contentDescription = null, tint = p.accent, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "Conseils pour prendre soin l'un de l'autre",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = p.text
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = cycleInfo.partnerCareAdvice,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = p.muted
                    )
                    Spacer(Modifier.height(10.dp))

                    val suggestions = when (today.phase) {
                        CyclePhase.PERIOD -> listOf(
                            "Massage du dos" to Icons.Rounded.Spa,
                            "Tisane chaude" to Icons.Rounded.Coffee,
                            "Douceur et repos" to Icons.Rounded.SelfImprovement
                        )
                        CyclePhase.OVULATION, CyclePhase.FERTILE -> listOf(
                            "Dîner romantique" to Icons.Rounded.Restaurant,
                            "Fleurs surprise" to Icons.Rounded.LocalFlorist,
                            "Mots doux" to Icons.Rounded.FavoriteBorder
                        )
                        else -> listOf(
                            "Soirée film" to Icons.Rounded.Movie,
                            "Cuisiner à deux" to Icons.Rounded.Restaurant,
                            "Écoute attentive" to Icons.Rounded.SelfImprovement
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        suggestions.forEach { (label, icon) ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = p.soft,
                                border = BorderStroke(0.5.dp, p.line),
                                modifier = Modifier
                                    .heightIn(min = 40.dp)
                                    .clickable {
                                        Toast.makeText(context, "Idée d'attention : $label", Toast.LENGTH_SHORT).show()
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(icon, contentDescription = null, tint = p.accent, modifier = Modifier.size(14.dp))
                                    Text(label, fontSize = 12.sp, color = p.text)
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = p.soft.copy(alpha = 0.65f),
                border = BorderStroke(0.5.dp, p.line),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.Info, contentDescription = null, tint = p.accent, modifier = Modifier.size(16.dp))
                    Text(
                        text = "Ces dates sont des estimations calculées à partir de la durée moyenne du cycle. Ce n'est ni un avis médical ni une méthode de contraception.",
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = p.muted
                    )
                }
            }
        }
    }
}

@Composable
private fun CurrentWeekStrip(cycleInfo: MenstrualCycleInfo) {
    val p = LocalCyclePalette.current
    val dayLetters = listOf("L", "M", "M", "J", "V", "S", "D")
    val weekDays = remember(cycleInfo) {
        val cal = Calendar.getInstance()
        cal.firstDayOfWeek = Calendar.MONDAY
        val dow = cal.get(Calendar.DAY_OF_WEEK)
        val deltaFromMonday = (dow - Calendar.MONDAY + 7) % 7
        cal.add(Calendar.DAY_OF_YEAR, -deltaFromMonday)
        (0..6).map { offset ->
            val dayCal = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, offset) }
            val ms = dayCal.timeInMillis
            Triple(dayLetters[offset], dayCal.get(Calendar.DAY_OF_MONTH), ms)
        }
    }
    val todayEpoch = CycleMath.epochDay(System.currentTimeMillis())

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        weekDays.forEach { (letter, dom, ms) ->
            val epoch = CycleMath.epochDay(ms)
            val isToday = epoch == todayEpoch
            val phase = CycleMath.phaseForDate(cycleInfo, ms)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .weight(1f)
                    .semantics { contentDescription = "$letter $dom ${phase?.label ?: ""}" }
            ) {
                Text(letter, fontSize = 11.sp, color = p.muted, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(6.dp))
                Box(
                    modifier = Modifier.size(34.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (phase == CyclePhase.OVULATION && !isToday) {
                        val ovuColor = p.ovulation
                        Canvas(Modifier.fillMaxSize()) {
                            drawRoundRect(
                                color = ovuColor,
                                cornerRadius = CornerRadius(size.width / 2, size.height / 2),
                                style = Stroke(
                                    width = 1.8.dp.toPx(),
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
                                )
                            )
                        }
                    } else if (isToday) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                                .background(p.accent)
                        )
                    } else if (phase == CyclePhase.PERIOD) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                                .background(p.period.copy(alpha = 0.22f))
                        )
                    } else if (phase == CyclePhase.FERTILE) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                                .background(p.fertile.copy(alpha = 0.18f))
                        )
                    }
                    Text(
                        text = dom.toString(),
                        fontSize = 13.sp,
                        fontWeight = if (isToday) FontWeight.Bold else FontWeight.Medium,
                        color = when {
                            isToday -> p.onAccent
                            phase == CyclePhase.PERIOD -> p.period
                            else -> p.text
                        }
                    )
                }
            }
        }
    }
}

@Composable
internal fun CycleOwnerPromptCard(
    onChooseMe: () -> Unit,
    onChoosePartner: () -> Unit
) {
    val p = LocalCyclePalette.current
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = p.soft,
        border = BorderStroke(1.dp, p.accent.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Ce cycle est :",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = p.text
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Choisis une fois qui suit et modifie les dates pour ce téléphone.",
                fontSize = 12.sp,
                color = p.muted
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onChooseMe,
                    colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Text("Le mien", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = onChoosePartner,
                    border = BorderStroke(1.dp, p.accent),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = p.accent),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Text("Celui de mon/ma partenaire", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
internal fun CycleDailyLogSummary(log: CycleDailyLogEntity) {
    val p = LocalCyclePalette.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (log.flow != "none") {
            val flowLabel = when (log.flow) {
                "spotting" -> "Spotting"
                "light" -> "Flux léger"
                "medium" -> "Flux moyen"
                "heavy" -> "Flux abondant"
                else -> log.flow
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.WaterDrop, contentDescription = null, tint = p.period, modifier = Modifier.size(14.dp))
                Text(flowLabel, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = p.period)
            }
        }
        if (log.moods.isNotEmpty()) {
            Text(
                text = "Humeur : " + log.moods.joinToString(", ") { cleanLegacyMoodLabel(it) },
                fontSize = 13.sp,
                color = p.text
            )
        }
        if (log.symptoms.isNotEmpty()) {
            Text(
                text = "Symptômes : " + log.symptoms.joinToString(", "),
                fontSize = 13.sp,
                color = p.text
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            if (log.waterGlasses > 0) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Rounded.WaterDrop, contentDescription = null, tint = p.accent, modifier = Modifier.size(14.dp))
                    Text("${log.waterGlasses} verres d'eau", fontSize = 13.sp, color = p.accent)
                }
            }
            if (log.hadIntimacy) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Rounded.FavoriteBorder, contentDescription = null, tint = p.period, modifier = Modifier.size(14.dp))
                    Text("Intimité partagée", fontSize = 13.sp, color = p.period)
                }
            }
        }
        if (log.note.isNotBlank()) {
            Text(
                text = "Note : « ${log.note} »",
                fontSize = 13.sp,
                fontStyle = FontStyle.Italic,
                color = p.muted
            )
        }
    }
}

internal fun CycleDailyLogEntity.isEmpty(): Boolean =
    flow == "none" && moods.isEmpty() && symptoms.isEmpty() && note.isBlank() && !hadIntimacy

internal fun normalizeCycleTag(raw: String): String =
    raw.lowercase(Locale.FRANCE).filter { it.isLetterOrDigit() }

/** Garde les anciennes humeurs enregistrées avec emoji lisibles sans emoji ajouté par l'interface. */
internal fun cleanLegacyMoodLabel(raw: String): String = raw.trim()

internal fun cycleDateKey(ms: Long): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(ms))

internal fun formatFrenchDayMonth(ms: Long): String {
    val cal = Calendar.getInstance().apply { timeInMillis = ms }
    val dom = cal.get(Calendar.DAY_OF_MONTH)
    val month = SimpleDateFormat("MMMM", Locale.FRANCE).format(Date(ms))
    return if (dom == 1) "1er $month" else "$dom $month"
}

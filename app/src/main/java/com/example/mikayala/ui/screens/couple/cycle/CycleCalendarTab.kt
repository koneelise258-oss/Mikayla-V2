package com.example.mikayala.ui.screens.couple.cycle

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun CycleCalendarTab(
    cycleInfo: MenstrualCycleInfo,
    today: CycleDay,
    readOnly: Boolean,
    onEditDay: (dateKey: String, dateMs: Long) -> Unit
) {
    val p = LocalCyclePalette.current
    var monthOffset by remember { mutableIntStateOf(0) }
    var selectedDayMs by remember { mutableStateOf<Long?>(null) }

    val monthCal = remember(monthOffset) {
        Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.MONTH, monthOffset)
        }
    }
    val monthTitle = remember(monthOffset) {
        SimpleDateFormat("MMMM yyyy", Locale.FRANCE)
            .format(monthCal.time)
            .replaceFirstChar { it.titlecase(Locale.FRANCE) }
    }
    val leadingBlanks = remember(monthOffset) {
        // Lundi en premier (0 = lundi .. 6 = dimanche)
        val dow = monthCal.get(Calendar.DAY_OF_WEEK)
        (dow - Calendar.MONDAY + 7) % 7
    }
    val daysInMonth = remember(monthOffset) {
        monthCal.getActualMaximum(Calendar.DAY_OF_MONTH)
    }
    val todayEpoch = CycleMath.epochDay(System.currentTimeMillis())

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(bottom = 36.dp)
    ) {
        // Bandeau violet en haut avec petit anneau
        item {
            val length = cycleInfo.cycleLengthDays.coerceIn(18, 60)
            val progress = (today.day.toFloat() / length.toFloat()).coerceIn(0f, 1f)
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = p.accent,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(modifier = Modifier.size(62.dp), contentAlignment = Alignment.Center) {
                        Canvas(Modifier.fillMaxSize()) {
                            drawArc(
                                color = p.onAccent.copy(alpha = 0.25f),
                                startAngle = -90f,
                                sweepAngle = 360f,
                                useCenter = false,
                                style = Stroke(5.dp.toPx(), cap = StrokeCap.Round)
                            )
                            drawArc(
                                color = p.onAccent,
                                startAngle = -90f,
                                sweepAngle = 360f * progress,
                                useCenter = false,
                                style = Stroke(5.dp.toPx(), cap = StrokeCap.Round)
                            )
                        }
                        Text(
                            text = "J${today.day}",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = p.onAccent
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (cycleInfo.isConfigured) today.phase.label else "Cycle non configuré",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = p.onAccent
                        )
                        if (cycleInfo.isConfigured) {
                            Spacer(Modifier.height(2.dp))
                            val subtitle = when {
                                today.lateDays > 0 -> "Règles attendues depuis ${today.lateDays} j"
                                else -> "Prochaines règles : dans ${today.daysToPeriod} j · Ovulation : dans ${today.daysToOvulation} j"
                            }
                            Text(
                                text = subtitle,
                                fontSize = 12.sp,
                                color = p.onAccent.copy(alpha = 0.88f)
                            )
                        }
                    }
                }
            }
        }

        // Grille mensuelle (glissement + flèches + Aujourd'hui)
        item {
            var dragDelta by remember { mutableFloatStateOf(0f) }
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = p.card,
                border = BorderStroke(1.dp, p.line),
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(monthOffset) {
                        detectHorizontalDragGestures(
                            onHorizontalDrag = { _, dragAmount -> dragDelta += dragAmount },
                            onDragEnd = {
                                if (dragDelta > 90f) monthOffset--
                                else if (dragDelta < -90f) monthOffset++
                                dragDelta = 0f
                            },
                            onDragCancel = { dragDelta = 0f }
                        )
                    }
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        IconButton(
                            onClick = { monthOffset-- },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Rounded.ChevronLeft, contentDescription = "Mois précédent", tint = p.text)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(monthTitle, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = p.text)
                            if (monthOffset != 0) {
                                TextButton(onClick = { monthOffset = 0 }) {
                                    Text("Aujourd'hui", fontSize = 12.sp, color = p.accent, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                        IconButton(
                            onClick = { monthOffset++ },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.Rounded.ChevronRight, contentDescription = "Mois suivant", tint = p.text)
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth()) {
                        listOf("Lun", "Mar", "Mer", "Jeu", "Ven", "Sam", "Dim").forEach { wd ->
                            Text(
                                text = wd,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = p.muted,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))

                    val totalCells = leadingBlanks + daysInMonth
                    val weeks = (totalCells + 6) / 7
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (w in 0 until weeks) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                for (cIdx in 0..6) {
                                    val idx = w * 7 + cIdx
                                    val dom = idx - leadingBlanks + 1
                                    if (dom in 1..daysInMonth) {
                                        val dayMs = remember(monthOffset, dom) {
                                            (monthCal.clone() as Calendar).apply {
                                                set(Calendar.DAY_OF_MONTH, dom)
                                            }.timeInMillis
                                        }
                                        val dayEpoch = CycleMath.epochDay(dayMs)
                                        val isToday = dayEpoch == todayEpoch
                                        val isFuture = dayEpoch > todayEpoch
                                        val phase = if (cycleInfo.isConfigured) CycleMath.phaseForDate(cycleInfo, dayMs) else null
                                        val key = remember(dayMs) { cycleDateKey(dayMs) }
                                        val hasNote = cycleInfo.dailyLogs[key]?.let { !it.isEmpty() } == true
                                        val phaseAlpha = if (isFuture) 0.42f else 0.85f

                                        val bgColor = when {
                                            isToday -> p.accent
                                            phase == CyclePhase.PERIOD -> p.period.copy(alpha = if (isFuture) 0.16f else 0.28f)
                                            phase == CyclePhase.FERTILE -> p.fertile.copy(alpha = if (isFuture) 0.15f else 0.28f)
                                            else -> Color.Transparent
                                        }
                                        val borderStroke = when {
                                            isToday -> null
                                            phase == CyclePhase.OVULATION -> BorderStroke(1.6.dp, p.ovulation.copy(alpha = phaseAlpha))
                                            else -> null
                                        }

                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .aspectRatio(1f)
                                                .clip(CircleShape)
                                                .clickable { selectedDayMs = dayMs }
                                                .semantics {
                                                    contentDescription = "$dom $monthTitle ${phase?.label ?: ""}"
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Surface(
                                                shape = CircleShape,
                                                color = bgColor,
                                                border = borderStroke,
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .padding(2.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Text(
                                                        text = dom.toString(),
                                                        fontSize = 13.sp,
                                                        fontWeight = if (isToday || phase == CyclePhase.PERIOD) FontWeight.Bold else FontWeight.Medium,
                                                        color = when {
                                                            isToday -> p.onAccent
                                                            phase == CyclePhase.PERIOD -> p.period.copy(alpha = if (isFuture) 0.72f else 1f)
                                                            phase == CyclePhase.OVULATION -> p.ovulation
                                                            isFuture -> p.muted
                                                            else -> p.text
                                                        }
                                                    )
                                                    if (hasNote) {
                                                        Box(
                                                            modifier = Modifier
                                                                .align(Alignment.BottomCenter)
                                                                .padding(bottom = 3.dp)
                                                                .size(5.dp)
                                                                .clip(CircleShape)
                                                                .background(if (isToday) p.onAccent else p.accent)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    } else {
                                        Spacer(Modifier.weight(1f).aspectRatio(1f))
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Les jours futurs plus clairs sont des estimations.",
                        fontSize = 11.sp,
                        color = p.muted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // Légende
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = p.card,
                border = BorderStroke(1.dp, p.line),
                modifier = Modifier.fillMaxWidth()
            ) {
                FlowRow(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LegendDot("Règles", p.period, filled = true)
                    LegendDot("Fenêtre fertile", p.fertile, filled = true)
                    LegendDot("Ovulation estimée", p.ovulation, filled = false)
                    LegendDot("Aujourd'hui", p.accent, filled = true)
                    LegendDot("Note enregistrée", p.accent, filled = true, small = true)
                }
            }
        }

        // Historique des cycles
        item {
            val starts = remember(cycleInfo.periodStarts, cycleInfo.lastPeriodStartDate, cycleInfo.isConfigured) {
                if (!cycleInfo.isConfigured) emptyList()
                else (cycleInfo.periodStarts + cycleInfo.lastPeriodStartDate)
                    .distinctBy(CycleMath::epochDay)
                    .sorted()
            }
            val avg = remember(starts) { CycleMath.averageLength(starts) }
            val df = remember { SimpleDateFormat("dd MMM yyyy", Locale.FRANCE) }

            Surface(
                shape = RoundedCornerShape(20.dp),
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
                        Text("Historique", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = p.text)
                        Text(
                            text = if (avg != null) "Moyenne : $avg jours" else "Durée réglée : ${cycleInfo.cycleLengthDays} j",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = p.accent
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    if (starts.isEmpty()) {
                        Text("Aucun cycle enregistré pour l'instant.", fontSize = 13.sp, color = p.muted)
                    } else {
                        val reversedIndices = starts.indices.reversed().take(6)
                        reversedIndices.forEachIndexed { pos, idx ->
                            val startMs = starts[idx]
                            val nextMs = starts.getOrNull(idx + 1)
                            val lenText = if (nextMs != null) {
                                val diff = (CycleMath.epochDay(nextMs) - CycleMath.epochDay(startMs)).toInt()
                                "$diff jours"
                            } else {
                                "Cycle en cours"
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 7.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(df.format(Date(startMs)), fontSize = 13.sp, color = p.text)
                                Text(lenText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = p.muted)
                            }
                            if (pos < reversedIndices.lastIndex) {
                                HorizontalDivider(color = p.line, thickness = 0.5.dp)
                            }
                        }
                    }
                }
            }
        }
    }

    // Détail d'un jour touché
    selectedDayMs?.let { dayMs ->
        val key = cycleDateKey(dayMs)
        val log = cycleInfo.dailyLogs[key]
        val phase = if (cycleInfo.isConfigured) CycleMath.phaseForDate(cycleInfo, dayMs) else null
        val title = SimpleDateFormat("EEEE d MMMM yyyy", Locale.FRANCE)
            .format(Date(dayMs))
            .replaceFirstChar { it.titlecase(Locale.FRANCE) }

        ModalBottomSheet(
            onDismissRequest = { selectedDayMs = null },
            containerColor = p.card
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = p.text)
                if (phase != null) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = p.soft
                    ) {
                        Text(
                            text = if (CycleMath.epochDay(dayMs) > todayEpoch) "${phase.label} · estimation" else phase.label,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = p.accent,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
                if (log != null && !log.isEmpty()) {
                    CycleDailyLogSummary(log = log)
                } else {
                    Text(
                        text = if (readOnly && cycleInfo.shareMode != "all") {
                            "Les notes détaillées de cette journée ne sont pas partagées."
                        } else {
                            "Aucune note enregistrée pour ce jour."
                        },
                        fontSize = 13.sp,
                        color = p.muted
                    )
                }
                if (!readOnly) {
                    Button(
                        onClick = {
                            selectedDayMs = null
                            onEditDay(key, dayMs)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.EditNote, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (log == null || log.isEmpty()) "Noter cette journée" else "Modifier cette journée")
                    }
                }
            }
        }
    }
}

@Composable
private fun LegendDot(label: String, color: Color, filled: Boolean, small: Boolean = false) {
    val p = LocalCyclePalette.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Surface(
            shape = CircleShape,
            color = if (filled) color else Color.Transparent,
            border = if (filled) null else BorderStroke(1.5.dp, color),
            modifier = Modifier.size(if (small) 7.dp else 11.dp)
        ) {}
        Text(label, fontSize = 12.sp, color = p.muted)
    }
}

package com.example.mikayala.ui.screens.couple

import android.app.DatePickerDialog
import android.widget.Toast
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mikayala.data.model.CycleDailyLogEntity
import com.example.mikayala.data.model.MenstrualCycleInfo
import com.example.mikayala.data.repository.MikayalaRepository
import com.example.mikayala.ui.screens.couple.cycle.CycleCalendarTab
import com.example.mikayala.ui.screens.couple.cycle.CycleLogDaySheet
import com.example.mikayala.ui.screens.couple.cycle.CycleNeedYouSheet
import com.example.mikayala.ui.screens.couple.cycle.CycleSettingsSheet
import com.example.mikayala.ui.screens.couple.cycle.CycleTheme
import com.example.mikayala.ui.screens.couple.cycle.CycleTodayTab
import com.example.mikayala.ui.screens.couple.cycle.LocalCyclePalette
import com.example.mikayala.ui.screens.couple.cycle.cycleDateKey
import com.example.mikayala.ui.screens.couple.cycle.normalizeCycleTag
import com.example.mikayala.util.CycleMath
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun FloCycleTrackerView(
    repository: MikayalaRepository,
    cycleInfo: MenstrualCycleInfo
) {
    CycleTheme {
        CycleTrackerContent(repository = repository, cycleInfo = cycleInfo)
    }
}

@Composable
private fun CycleTrackerContent(
    repository: MikayalaRepository,
    cycleInfo: MenstrualCycleInfo
) {
    val p = LocalCyclePalette.current
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("mikayala_prefs", android.content.Context.MODE_PRIVATE) }

    var selectedTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Aujourd'hui, 1 = Calendrier
    BackHandler(enabled = selectedTab != 0) { selectedTab = 0 }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showNeedYouSheet by remember { mutableStateOf(false) }
    var logDayTarget by remember { mutableStateOf<Pair<String, Long>?>(null) }
    var startPeriodConfirmMs by remember { mutableStateOf<Long?>(null) }

    var partnerViewPref by remember(cycleInfo.ownerId, cycleInfo.isConfigured) {
        mutableStateOf(repository.isCyclePartnerView())
    }
    val coupleSpace by repository.activeCoupleSpace.collectAsState()
    androidx.compose.runtime.LaunchedEffect(coupleSpace.id) {
        if (coupleSpace.isPaired && coupleSpace.id.isNotBlank()) {
            repository.refreshCoupleItemsNow()
        }
    }
    val me = remember(coupleSpace, cycleInfo.ownerId) {
        repository.resolveCoupleMembers().first.ifBlank { prefs.getString("user_id", "").orEmpty() }
    }
    val readOnly = when {
        cycleInfo.ownerId.isNotBlank() && me.isNotBlank() -> cycleInfo.ownerId != me
        else -> partnerViewPref
    }
    val needsOwnerChoice = !cycleInfo.isConfigured && cycleInfo.ownerId.isBlank() && !prefs.contains("cycle_is_partner_view")

    val today = remember(cycleInfo) { CycleMath.today(cycleInfo) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(p.bg)
    ) {
        // Deux onglets en haut : « Aujourd'hui » et « Calendrier »
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = p.soft,
            border = BorderStroke(1.dp, p.line),
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf("Aujourd'hui", "Calendrier").forEachIndexed { idx, title ->
                    val active = selectedTab == idx
                    Surface(
                        onClick = { selectedTab = idx },
                        shape = RoundedCornerShape(11.dp),
                        color = if (active) p.card else Color.Transparent,
                        shadowElevation = if (active) 2.dp else 0.dp,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 8.dp)) {
                            Text(
                                text = title,
                                fontSize = 14.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = if (active) p.accent else p.muted
                            )
                        }
                    }
                }
            }
        }

        if (selectedTab == 0) {
            CycleTodayTab(
                cycleInfo = cycleInfo,
                today = today,
                readOnly = readOnly,
                needsOwnerChoice = needsOwnerChoice,
                onChooseMe = {
                    repository.setCycleOwnerToMe()
                    partnerViewPref = false
                },
                onChoosePartner = {
                    repository.setCyclePartnerView(true)
                    partnerViewPref = true
                },
                onOpenSettings = { showSettingsSheet = true },
                onToggleQuickFeeling = { label, isSymptom ->
                    if (!readOnly) {
                        val todayKey = cycleDateKey(System.currentTimeMillis())
                        val cur = cycleInfo.dailyLogs[todayKey] ?: CycleDailyLogEntity(dateKey = todayKey)
                        val updated = if (isSymptom) {
                            val match = cur.symptoms.firstOrNull { normalizeCycleTag(it) == normalizeCycleTag(label) }
                            val list = if (match != null) cur.symptoms - match else cur.symptoms + label
                            cur.copy(symptoms = list)
                        } else {
                            val match = cur.moods.firstOrNull { normalizeCycleTag(it) == normalizeCycleTag(label) }
                            val list = if (match != null) cur.moods - match else cur.moods + label
                            cur.copy(moods = list)
                        }
                        repository.saveCycleDailyLog(updated)
                    }
                },
                onOpenLogToday = {
                    val now = System.currentTimeMillis()
                    logDayTarget = cycleDateKey(now) to now
                },
                onStartPeriodClick = {
                    val cal = Calendar.getInstance()
                    DatePickerDialog(
                        context,
                        { _, y, m, d ->
                            val chosen = Calendar.getInstance().apply { set(y, m, d, 0, 0, 0); set(Calendar.MILLISECOND, 0) }
                            startPeriodConfirmMs = chosen.timeInMillis
                        },
                        cal.get(Calendar.YEAR),
                        cal.get(Calendar.MONTH),
                        cal.get(Calendar.DAY_OF_MONTH)
                    ).show()
                },
                onOpenNeedYou = { showNeedYouSheet = true }
            )
        } else {
            CycleCalendarTab(
                cycleInfo = cycleInfo,
                today = today,
                readOnly = readOnly,
                onEditDay = { key, ms -> logDayTarget = key to ms }
            )
        }
    }

    if (showSettingsSheet) {
        CycleSettingsSheet(
            cycleInfo = cycleInfo,
            readOnly = readOnly,
            repository = repository,
            onDismiss = {
                partnerViewPref = repository.isCyclePartnerView()
                showSettingsSheet = false
            }
        )
    }

    logDayTarget?.let { (dateKey, dateMs) ->
        val existing = cycleInfo.dailyLogs[dateKey] ?: CycleDailyLogEntity(dateKey = dateKey)
        CycleLogDaySheet(
            dateKey = dateKey,
            dateMs = dateMs,
            initialLog = existing,
            onSave = { updated ->
                repository.saveCycleDailyLog(updated)
                logDayTarget = null
                Toast.makeText(context, "Journée enregistrée", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { logDayTarget = null }
        )
    }

    if (showNeedYouSheet) {
        CycleNeedYouSheet(
            repository = repository,
            onDismiss = { showNeedYouSheet = false }
        )
    }

    startPeriodConfirmMs?.let { ms ->
        val df = remember { SimpleDateFormat("dd MMMM yyyy", Locale.FRANCE) }
        AlertDialog(
            onDismissRequest = { startPeriodConfirmMs = null },
            containerColor = p.card,
            title = { Text("Mes règles ont commencé", color = p.text, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Enregistrer le début des règles le ${df.format(Date(ms))} ?",
                    color = p.muted,
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        repository.startPeriod(ms)
                        startPeriodConfirmMs = null
                        Toast.makeText(context, "Nouveau cycle enregistré", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = p.period, contentColor = Color.White)
                ) { Text("Confirmer") }
            },
            dismissButton = {
                TextButton(onClick = { startPeriodConfirmMs = null }) { Text("Annuler", color = p.muted) }
            }
        )
    }
}

package com.example.mikayala.ui.screens.couple.cycle

import android.app.DatePickerDialog
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.example.mikayala.ui.screens.couple.CYCLE_NOTE_PRESETS
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CycleSettingsSheet(
    cycleInfo: MenstrualCycleInfo,
    readOnly: Boolean,
    repository: MikayalaRepository,
    onDismiss: () -> Unit
) {
    val p = LocalCyclePalette.current
    val context = LocalContext.current
    val df = remember { SimpleDateFormat("dd MMMM yyyy", Locale.FRANCE) }

    var tempStartDateMillis by remember(cycleInfo.lastPeriodStartDate) { mutableLongStateOf(cycleInfo.lastPeriodStartDate) }
    var tempCycleLength by remember(cycleInfo.cycleLengthDays) { mutableIntStateOf(cycleInfo.cycleLengthDays.coerceIn(18, 45)) }
    var tempPeriodDuration by remember(cycleInfo.periodDurationDays) { mutableIntStateOf(cycleInfo.periodDurationDays.coerceIn(2, 12)) }
    var shareAll by remember(cycleInfo.shareMode) { mutableStateOf(cycleInfo.shareMode == "all") }
    var showStartPeriodConfirm by remember { mutableStateOf<Long?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = p.card
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Paramètres du cycle",
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = p.text
            )
            Text(
                text = "Ajuste la durée moyenne de ton cycle et des règles pour affiner les estimations.",
                fontSize = 13.sp,
                color = p.muted
            )

            if (!readOnly) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = p.soft,
                    border = BorderStroke(1.dp, p.line),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clickable {
                            val cal = Calendar.getInstance().apply { timeInMillis = tempStartDateMillis }
                            DatePickerDialog(
                                context,
                                { _, y, m, d ->
                                    val newCal = Calendar.getInstance().apply { set(y, m, d, 0, 0, 0); set(Calendar.MILLISECOND, 0) }
                                    tempStartDateMillis = newCal.timeInMillis
                                },
                                cal.get(Calendar.YEAR),
                                cal.get(Calendar.MONTH),
                                cal.get(Calendar.DAY_OF_MONTH)
                            ).show()
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Début des dernières règles :", fontSize = 12.sp, color = p.muted)
                            Text(
                                text = df.format(Date(tempStartDateMillis)),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = p.period
                            )
                        }
                        Icon(Icons.Rounded.CalendarMonth, contentDescription = null, tint = p.period)
                    }
                }

                // Stepper Durée du cycle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Durée du cycle", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = p.text)
                        Text("Actuellement : ${cycleInfo.cycleLengthDays} jours", fontSize = 12.sp, color = p.muted)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { if (tempCycleLength > 18) tempCycleLength-- }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Rounded.RemoveCircleOutline, contentDescription = "Diminuer", tint = p.accent)
                        }
                        Text("$tempCycleLength j", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = p.text)
                        IconButton(onClick = { if (tempCycleLength < 45) tempCycleLength++ }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Rounded.AddCircleOutline, contentDescription = "Augmenter", tint = p.accent)
                        }
                    }
                }

                // Stepper Durée des règles
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Durée des règles", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = p.text)
                        Text("Moyenne : 5 jours", fontSize = 12.sp, color = p.muted)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { if (tempPeriodDuration > 2) tempPeriodDuration-- }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Rounded.RemoveCircleOutline, contentDescription = "Diminuer", tint = p.period)
                        }
                        Text("$tempPeriodDuration j", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = p.text)
                        IconButton(onClick = { if (tempPeriodDuration < 12) tempPeriodDuration++ }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Rounded.AddCircleOutline, contentDescription = "Augmenter", tint = p.period)
                        }
                    }
                }

                // Bouton toujours présent : Mes règles ont commencé
                OutlinedButton(
                    onClick = {
                        val cal = Calendar.getInstance()
                        DatePickerDialog(
                            context,
                            { _, y, m, d ->
                                val chosen = Calendar.getInstance().apply { set(y, m, d, 0, 0, 0); set(Calendar.MILLISECOND, 0) }
                                showStartPeriodConfirm = chosen.timeInMillis
                            },
                            cal.get(Calendar.YEAR),
                            cal.get(Calendar.MONTH),
                            cal.get(Calendar.DAY_OF_MONTH)
                        ).show()
                    },
                    border = BorderStroke(1.dp, p.period),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = p.period),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Rounded.WaterDrop, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Mes règles ont commencé", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }

                HorizontalDivider(color = p.line, thickness = 0.6.dp)

                // Partage privé
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Partager mes symptômes et mes notes",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = p.text,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    )
                    Switch(
                        checked = shareAll,
                        onCheckedChange = { checked ->
                            shareAll = checked
                            repository.setCycleShareMode(if (checked) "all" else "phase")
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = p.onAccent,
                            checkedTrackColor = p.accent
                        )
                    )
                }
            }

            Text(
                text = "La phase et les dates sont partagées avec ton ou ta partenaire. Tes symptômes et tes notes restent privés, sauf si tu actives le partage.",
                fontSize = 12.sp,
                color = p.muted
            )

            // Changer le rôle si nécessaire
            TextButton(
                onClick = {
                    if (readOnly) repository.setCycleOwnerToMe() else repository.setCyclePartnerView(true)
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
            ) {
                Text(
                    text = if (readOnly) "Ce cycle est le mien" else "Basculer en lecture seule (cycle partenaire)",
                    fontSize = 13.sp,
                    color = p.muted
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Fermer", color = p.muted)
                }
                if (!readOnly) {
                    Button(
                        onClick = {
                            repository.updateFloCycleSettings(
                                startDate = tempStartDateMillis,
                                cycleLength = tempCycleLength,
                                periodDuration = tempPeriodDuration
                            )
                            onDismiss()
                            Toast.makeText(context, "Cycle mis à jour", Toast.LENGTH_SHORT).show()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1.3f).heightIn(min = 48.dp)
                    ) {
                        Text("Enregistrer", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }

    showStartPeriodConfirm?.let { chosenMs ->
        AlertDialog(
            onDismissRequest = { showStartPeriodConfirm = null },
            containerColor = p.card,
            title = { Text("Nouveau début de règles", color = p.text, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Enregistrer le début des règles le ${df.format(Date(chosenMs))} ?",
                    color = p.muted,
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        repository.startPeriod(chosenMs)
                        showStartPeriodConfirm = null
                        onDismiss()
                        Toast.makeText(context, "Début de règles enregistré", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = p.period, contentColor = Color.White)
                ) { Text("Confirmer") }
            },
            dismissButton = {
                TextButton(onClick = { showStartPeriodConfirm = null }) { Text("Annuler", color = p.muted) }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun CycleLogDaySheet(
    dateKey: String,
    dateMs: Long,
    initialLog: CycleDailyLogEntity,
    onSave: (CycleDailyLogEntity) -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalCyclePalette.current
    var selectedFlow by remember(dateKey) { mutableStateOf(initialLog.flow) }
    var selectedMoods by remember(dateKey) { mutableStateOf(initialLog.moods.toSet()) }
    var selectedSymptoms by remember(dateKey) { mutableStateOf(initialLog.symptoms.toSet()) }
    var waterCount by remember(dateKey) { mutableIntStateOf(initialLog.waterGlasses) }
    var hadIntimacy by remember(dateKey) { mutableStateOf(initialLog.hadIntimacy) }
    var note by remember(dateKey) { mutableStateOf(initialLog.note) }

    val flowOptions = listOf("none" to "Aucun", "light" to "Léger", "medium" to "Moyen", "heavy" to "Abondant")
    val moodOptions = listOf("Bien", "Heureuse", "Amoureuse", "Sensible", "Fatiguée", "Sereine", "Irritable", "Énergie")
    val symptomOptions = listOf("Crampes", "Maux de tête", "Fatigue", "Ballonnements", "Seins sensibles", "Mal de dos", "Acné", "Douceur")
    val titleDate = remember(dateMs) {
        SimpleDateFormat("EEEE d MMMM", Locale.FRANCE)
            .format(Date(dateMs))
            .replaceFirstChar { it.titlecase(Locale.FRANCE) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = p.card
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Noter ma journée", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = p.text)
            Text(titleDate, fontSize = 13.sp, color = p.accent, fontWeight = FontWeight.SemiBold)

            Text("Flux :", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = p.text)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                flowOptions.forEach { (id, label) ->
                    val selected = selectedFlow == id
                    CycleOptionChip(label = label, selected = selected, activeColor = p.period) {
                        selectedFlow = id
                    }
                }
            }

            Text("Humeur :", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = p.text)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                moodOptions.forEach { item ->
                    val existing = selectedMoods.firstOrNull { normalizeCycleTag(it) == normalizeCycleTag(item) }
                    CycleOptionChip(
                        label = item,
                        selected = existing != null,
                        activeColor = p.accent
                    ) {
                        selectedMoods = if (existing != null) selectedMoods - existing else selectedMoods + item
                    }
                }
            }

            Text("Symptômes :", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = p.text)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                symptomOptions.forEach { item ->
                    val active = item in selectedSymptoms
                    CycleOptionChip(label = item, selected = active, activeColor = p.period) {
                        selectedSymptoms = if (active) selectedSymptoms - item else selectedSymptoms + item
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.WaterDrop, contentDescription = null, tint = p.accent, modifier = Modifier.size(18.dp))
                    Text("Verres d'eau", fontSize = 14.sp, color = p.text)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { if (waterCount > 0) waterCount-- }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.RemoveCircleOutline, contentDescription = "Moins d'eau", tint = p.accent)
                    }
                    Text("$waterCount", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = p.accent)
                    IconButton(onClick = { if (waterCount < 15) waterCount++ }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.AddCircleOutline, contentDescription = "Plus d'eau", tint = p.accent)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.FavoriteBorder, contentDescription = null, tint = p.period, modifier = Modifier.size(18.dp))
                    Text("Intimité partagée", fontSize = 14.sp, color = p.text)
                }
                Switch(
                    checked = hadIntimacy,
                    onCheckedChange = { hadIntimacy = it },
                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = p.period)
                )
            }

            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("Note personnelle") },
                maxLines = 3,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = p.accent,
                    unfocusedBorderColor = p.line,
                    focusedTextColor = p.text,
                    unfocusedTextColor = p.text
                )
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Annuler", color = p.muted, fontSize = 14.sp)
                }
                Button(
                    onClick = {
                        onSave(
                            CycleDailyLogEntity(
                                dateKey = dateKey,
                                flow = selectedFlow,
                                moods = selectedMoods.toList(),
                                symptoms = selectedSymptoms.toList(),
                                waterGlasses = waterCount,
                                hadIntimacy = hadIntimacy,
                                note = note
                            )
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1.3f).heightIn(min = 48.dp)
                ) {
                    Text("Enregistrer", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun CycleOptionChip(
    label: String,
    selected: Boolean,
    activeColor: Color,
    onClick: () -> Unit
) {
    val p = LocalCyclePalette.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) activeColor.copy(alpha = 0.22f) else p.soft,
        border = BorderStroke(1.dp, if (selected) activeColor else p.line),
        modifier = Modifier.heightIn(min = 44.dp)
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) p.text else p.muted,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun CycleNeedYouSheet(
    repository: MikayalaRepository,
    onDismiss: () -> Unit
) {
    val p = LocalCyclePalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sending by remember { mutableStateOf(false) }
    var customText by remember { mutableStateOf("") }
    var showVibrateDialog by remember { mutableStateOf(false) }

    fun sendNote(text: String) {
        if (sending || text.isBlank()) return
        sending = true
        scope.launch {
            val ok = repository.sendPartnerNote(text.trim())
            sending = false
            Toast.makeText(
                context,
                if (ok) "Envoyé" else "Envoi impossible : vérifie Internet.",
                Toast.LENGTH_SHORT
            ).show()
            if (ok) onDismiss()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = p.card
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("J'ai besoin de toi", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = p.text)
            Text(
                text = "Envoie tout de suite une notification à ton ou ta partenaire, sans écrire dans la discussion.",
                fontSize = 13.sp,
                color = p.muted
            )

            OutlinedButton(
                onClick = { showVibrateDialog = true },
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, p.accent),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Vibration,
                    contentDescription = null,
                    tint = p.accent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Faire vibrer son téléphone",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = p.accent
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CYCLE_NOTE_PRESETS.forEach { preset ->
                    Surface(
                        onClick = { sendNote(preset) },
                        enabled = !sending,
                        shape = RoundedCornerShape(14.dp),
                        color = p.soft,
                        border = BorderStroke(1.dp, p.line),
                        modifier = Modifier.heightIn(min = 44.dp)
                    ) {
                        Text(
                            text = preset,
                            fontSize = 13.sp,
                            color = p.text,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        )
                    }
                }
            }

            OutlinedTextField(
                value = customText,
                onValueChange = { customText = it.take(180) },
                placeholder = { Text("Écrire mon propre mot…") },
                modifier = Modifier.fillMaxWidth(),
                maxLines = 3,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = p.accent,
                    unfocusedBorderColor = p.line,
                    focusedTextColor = p.text,
                    unfocusedTextColor = p.text
                )
            )

            Button(
                onClick = { sendNote(customText) },
                enabled = customText.isNotBlank() && !sending,
                colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (sending) "Envoi…" else "Envoyer le mot", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }

    if (showVibrateDialog) {
        com.example.mikayala.ui.components.PartnerVibrationDialog(
            repository = repository,
            onDismiss = { showVibrateDialog = false }
        )
    }
}

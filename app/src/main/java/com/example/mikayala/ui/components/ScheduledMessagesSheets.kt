package com.example.mikayala.ui.components

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mikayala.theme.MikayalaColors
import com.example.mikayala.util.ScheduledMessage
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private const val SCHEDULED_WARNING_NOTE =
    "Ton téléphone doit être allumé et connecté à l'heure prévue. Sinon, le message partira dès que possible."

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ScheduleMessageSheet(
    initialText: String,
    initialAtMillis: Long? = null,
    initialSilent: Boolean = false,
    isEditing: Boolean = false,
    onConfirm: (text: String, atMillis: Long, silent: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = MikayalaColors
    val defaultTime = remember(initialAtMillis) {
        val now = System.currentTimeMillis()
        if (initialAtMillis != null && initialAtMillis > now + 60_000L) initialAtMillis else now + 3_600_000L
    }
    var text by remember(initialText) { mutableStateOf(initialText) }
    var selectedAt by remember(defaultTime) { mutableLongStateOf(defaultTime) }
    var silent by remember(initialSilent) { mutableStateOf(initialSilent) }

    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var pickedDateUtc by remember { mutableLongStateOf(selectedAt) }

    val formatter = remember { SimpleDateFormat("EEEE d MMM à HH:mm", Locale.FRANCE) }

    fun presetInOneHour(): Long = System.currentTimeMillis() + 3_600_000L

    fun presetTonight21(): Long {
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 21)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        if (cal.timeInMillis <= System.currentTimeMillis() + 60_000L) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return cal.timeInMillis
    }

    fun presetTomorrow8(): Long {
        val cal = Calendar.getInstance()
        cal.add(Calendar.DAY_OF_YEAR, 1)
        cal.set(Calendar.HOUR_OF_DAY, 8)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.modal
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
            Text(
                text = if (isEditing) "Modifier le message programmé" else "Programmer l'envoi",
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary
            )

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = palette.secondarySoft,
                border = BorderStroke(0.6.dp, palette.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = SCHEDULED_WARNING_NOTE,
                    fontSize = 12.sp,
                    color = palette.textSecondary,
                    modifier = Modifier.padding(12.dp)
                )
            }

            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("Message") },
                maxLines = 5,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("schedule_message_text_input")
            )

            Text("Choix rapides", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = palette.textSecondary)

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    "Dans 1 heure" to { presetInOneHour() },
                    "Ce soir à 21 h" to { presetTonight21() },
                    "Demain à 8 h" to { presetTomorrow8() }
                ).forEach { (label, compute) ->
                    Surface(
                        onClick = { selectedAt = compute() },
                        shape = RoundedCornerShape(14.dp),
                        color = palette.surfaceElevated,
                        border = BorderStroke(1.dp, palette.border),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = palette.textPrimary)
                        }
                    }
                }
                Surface(
                    onClick = { showDatePicker = true },
                    shape = RoundedCornerShape(14.dp),
                    color = palette.accentSoft,
                    border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("schedule_pick_datetime_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Choisir la date et l'heure",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.accent
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = palette.surfaceElevated,
                border = BorderStroke(0.6.dp, palette.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Schedule,
                        contentDescription = null,
                        tint = palette.secondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Envoi prévu", fontSize = 12.sp, color = palette.textMuted)
                        Text(
                            text = formatter.format(Date(selectedAt)).replaceFirstChar { it.uppercase() },
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textPrimary
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.NotificationsOff,
                    contentDescription = null,
                    tint = palette.textSecondary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "Envoyer sans son",
                    fontSize = 14.sp,
                    color = palette.textPrimary,
                    modifier = Modifier.weight(1f)
                )
                Switch(checked = silent, onCheckedChange = { silent = it })
            }

            Button(
                onClick = { onConfirm(text.trim(), selectedAt, silent) },
                enabled = text.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = Color.White),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("schedule_confirm_button")
            ) {
                Text(
                    text = if (isEditing) "Enregistrer les modifications" else "Programmer le message",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }

    if (showDatePicker) {
        val todayUtc = remember {
            val local = Calendar.getInstance()
            val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
            utc.clear()
            utc.set(local.get(Calendar.YEAR), local.get(Calendar.MONTH), local.get(Calendar.DAY_OF_MONTH))
            utc.timeInMillis
        }
        val initialUtc = remember(selectedAt) {
            val local = Calendar.getInstance().apply { timeInMillis = selectedAt }
            val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
            utc.clear()
            utc.set(local.get(Calendar.YEAR), local.get(Calendar.MONTH), local.get(Calendar.DAY_OF_MONTH))
            utc.timeInMillis
        }
        val dateState = rememberDatePickerState(
            initialSelectedDateMillis = initialUtc,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean = utcTimeMillis >= todayUtc
            }
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickedDateUtc = dateState.selectedDateMillis ?: initialUtc
                        showDatePicker = false
                        showTimePicker = true
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("Suivant", color = palette.accent) }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Annuler", color = palette.textSecondary)
                }
            }
        ) {
            DatePicker(state = dateState)
        }
    }

    if (showTimePicker) {
        val currentCal = remember(selectedAt) { Calendar.getInstance().apply { timeInMillis = selectedAt } }
        val timeState = rememberTimePickerState(
            initialHour = currentCal.get(Calendar.HOUR_OF_DAY),
            initialMinute = currentCal.get(Calendar.MINUTE),
            is24Hour = true
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            containerColor = palette.modal,
            title = { Text("Choisir l'heure", color = palette.textPrimary, fontWeight = FontWeight.Bold) },
            text = { TimePicker(state = timeState) },
            confirmButton = {
                TextButton(
                    onClick = {
                        val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                            timeInMillis = pickedDateUtc
                        }
                        val localCal = Calendar.getInstance().apply {
                            set(Calendar.YEAR, utcCal.get(Calendar.YEAR))
                            set(Calendar.MONTH, utcCal.get(Calendar.MONTH))
                            set(Calendar.DAY_OF_MONTH, utcCal.get(Calendar.DAY_OF_MONTH))
                            set(Calendar.HOUR_OF_DAY, timeState.hour)
                            set(Calendar.MINUTE, timeState.minute)
                            set(Calendar.SECOND, 0)
                            set(Calendar.MILLISECOND, 0)
                        }
                        selectedAt = maxOf(localCal.timeInMillis, System.currentTimeMillis() + 60_000L)
                        showTimePicker = false
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { Text("Valider", color = palette.accent) }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Annuler", color = palette.textSecondary)
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduledMessagesListSheet(
    items: List<ScheduledMessage>,
    onEdit: (ScheduledMessage) -> Unit,
    onSendNow: (ScheduledMessage) -> Unit,
    onCancel: (ScheduledMessage) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = MikayalaColors
    val formatter = remember { SimpleDateFormat("EEE d MMM à HH:mm", Locale.FRANCE) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.modal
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
            Text(
                text = "Messages programmés (${items.size})",
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary
            )

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = palette.secondarySoft,
                border = BorderStroke(0.6.dp, palette.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = SCHEDULED_WARNING_NOTE,
                    fontSize = 12.sp,
                    color = palette.textSecondary,
                    modifier = Modifier.padding(12.dp)
                )
            }

            if (items.isEmpty()) {
                Text("Aucun message programmé.", fontSize = 14.sp, color = palette.textMuted)
            } else {
                items.forEach { msg ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = palette.surfaceElevated,
                        border = BorderStroke(0.8.dp, palette.border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.Schedule,
                                    contentDescription = null,
                                    tint = palette.accent,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = formatter.format(Date(msg.at)).replaceFirstChar { it.uppercase() },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.accent,
                                    modifier = Modifier.weight(1f)
                                )
                                if (msg.silent) {
                                    Icon(
                                        imageVector = Icons.Rounded.NotificationsOff,
                                        contentDescription = "Sans son",
                                        tint = palette.textMuted,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text("Sans son", fontSize = 11.sp, color = palette.textMuted)
                                }
                            }
                            Text(
                                text = msg.text,
                                fontSize = 14.sp,
                                color = palette.textPrimary
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TextButton(
                                    onClick = { onEdit(msg) },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Modifier", fontSize = 13.sp)
                                }
                                TextButton(
                                    onClick = { onSendNow(msg) },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Envoyer", fontSize = 13.sp)
                                }
                                IconButton(
                                    onClick = { onCancel(msg) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Annuler le message programmé",
                                        tint = palette.danger,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(4.dp))
        }
    }
}

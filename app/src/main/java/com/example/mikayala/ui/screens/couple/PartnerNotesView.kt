package com.example.mikayala.ui.screens.couple

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.example.mikayala.ui.components.PartnerVibrationDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mikayala.data.repository.MikayalaRepository
import com.example.mikayala.theme.MikayalaColors
import com.example.mikayala.util.PartnerNotesStore
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Petits mots prêts à envoyer (onglet « Mots » de l'espace couple). */
val COUPLE_NOTE_PRESETS = listOf(
    "J'ai besoin d'un câlin 🤗",
    "Je viens te voir 🚶",
    "N'oublie pas notre rendez-vous 📅",
    "Tu me manques 💜",
    "Appelle-moi quand tu peux 📞",
    "Je pense à toi 💭",
    "J'ai besoin de te parler 🗣️",
    "Bonne nuit mon amour 🌙",
    "Je suis fier(ère) de toi ✨",
    "Rentre bien, préviens-moi 🏠"
)

/** Petits mots pour l'onglet Cycle : dire simplement ce qui ne va pas et ce dont on a besoin. */
val CYCLE_NOTE_PRESETS = listOf(
    "J'ai mal au ventre 😣",
    "J'ai besoin de chocolat 🍫",
    "Une bouillotte s'il te plaît 🔥",
    "J'ai besoin de calme aujourd'hui 🌿",
    "Je suis fatiguée, sois doux 💤",
    "Un câlin me ferait du bien 🤗",
    "Je ne me sens pas bien, viens me voir 💜"
)

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun PartnerNotesView(
    repository: MikayalaRepository,
    presets: List<String> = COUPLE_NOTE_PRESETS,
    title: String = "Petits mots",
    subtitle: String = "Envoie une notification à ton/ta partenaire, sans écrire dans la discussion.",
    showHistory: Boolean = true
) {
    val context = LocalContext.current
    val palette = MikayalaColors
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { PartnerNotesStore.load(context) }
    val history by PartnerNotesStore.history.collectAsState()
    val custom by PartnerNotesStore.custom.collectAsState()
    val partnerName by repository.userSettings.collectAsState()
    var sending by remember { mutableStateOf(false) }
    var customText by remember { mutableStateOf("") }
    var keepCustom by remember { mutableStateOf(true) }
    var toDelete by remember { mutableStateOf<String?>(null) }
    var showVibrateDialog by remember { mutableStateOf(false) }

    fun send(text: String, saveAsPreset: Boolean = false) {
        if (sending || text.isBlank()) return
        sending = true
        scope.launch {
            val ok = repository.sendPartnerNote(text)
            sending = false
            if (ok) {
                if (saveAsPreset) PartnerNotesStore.saveCustom(context, text)
                Toast.makeText(context, "Envoyé à ${partnerName.partnerNickname.ifBlank { "ton amour" }} 💜", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "Envoi impossible : vérifie Internet et que vous êtes bien liés.", Toast.LENGTH_LONG).show()
            }
        }
    }

    @Composable
    fun Chip(text: String, removable: Boolean) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.border),
            modifier = Modifier
                .clip(RoundedCornerShape(18.dp))
                .combinedClickable(
                    enabled = !sending,
                    onClick = { send(text) },
                    onLongClick = { if (removable) toDelete = text }
                )
        ) {
            Text(text, fontSize = 14.sp, color = palette.textPrimary, modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp))
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(bottom = 32.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
                Text(subtitle, fontSize = 13.sp, color = palette.textSecondary)
                OutlinedButton(
                    onClick = { showVibrateDialog = true },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.6f)),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Vibration,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Faire vibrer son téléphone", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = palette.accent)
                }
            }
        }
        item {
            Text("Touche un mot pour l'envoyer", fontSize = 12.sp, color = palette.textMuted)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                presets.forEach { Chip(it, removable = false) }
            }
        }
        if (custom.isNotEmpty()) {
            item {
                Text("Mes mots à moi (appui long pour retirer)", fontSize = 12.sp, color = palette.textMuted)
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    custom.forEach { Chip(it, removable = true) }
                }
            }
        }
        item {
            Surface(shape = RoundedCornerShape(18.dp), color = palette.surface, border = BorderStroke(1.dp, palette.border)) {
                Column(Modifier.fillMaxWidth().padding(14.dp)) {
                    Text("Mot personnalisé", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = customText,
                        onValueChange = { customText = it.take(180) },
                        placeholder = { Text("Écris ce dont tu as besoin…") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        maxLines = 4
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = keepCustom, onCheckedChange = { keepCustom = it })
                        Text("Garder ce mot pour plus tard", fontSize = 13.sp, color = palette.textSecondary)
                    }
                    Button(
                        onClick = { send(customText, saveAsPreset = keepCustom); customText = "" },
                        enabled = customText.isNotBlank() && !sending,
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (sending) "Envoi…" else "Envoyer la notification", color = Color.White) }
                }
            }
        }
        if (showHistory && history.isNotEmpty()) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Derniers mots", fontSize = 12.sp, color = palette.textMuted, modifier = Modifier.weight(1f))
                    TextButton(onClick = { PartnerNotesStore.clearHistory(context) }) { Text("Effacer", fontSize = 12.sp) }
                }
            }
            items(history.take(30)) { note ->
                val time = remember(note.timestamp) { SimpleDateFormat("dd MMM, HH:mm", Locale.FRANCE).format(Date(note.timestamp)) }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = if (note.fromMe) Arrangement.End else Arrangement.Start
                ) {
                    if (note.fromMe) Spacer(Modifier.width(40.dp))
                    Column(
                        Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (note.fromMe) palette.accentSoft else palette.secondarySoft)
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(note.text, fontSize = 14.sp, color = palette.textPrimary)
                        Text(
                            (if (note.fromMe) "Envoyé" else "De ${note.author}") + " · $time",
                            fontSize = 11.sp, color = palette.textMuted
                        )
                    }
                    if (!note.fromMe) Spacer(Modifier.width(40.dp))
                }
            }
        }
    }

    toDelete?.let { text ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Retirer ce mot ?") },
            text = { Text(text) },
            confirmButton = { TextButton(onClick = { PartnerNotesStore.removeCustom(context, text); toDelete = null }) { Text("Retirer") } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Annuler") } }
        )
    }

    if (showVibrateDialog) {
        PartnerVibrationDialog(
            repository = repository,
            onDismiss = { showVibrateDialog = false }
        )
    }
}

/** Version compacte pour l'onglet Cycle (petits mots seulement, sans historique). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CycleNotesCard(repository: MikayalaRepository) {
    val context = LocalContext.current
    val palette = MikayalaColors
    val scope = rememberCoroutineScope()
    var sending by remember { mutableStateOf(false) }
    Surface(shape = RoundedCornerShape(22.dp), color = palette.surface, border = BorderStroke(1.dp, palette.border)) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(palette.accent))
                Spacer(Modifier.width(8.dp))
                Text("Dire à mon partenaire", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = palette.textPrimary)
            }
            Spacer(Modifier.height(4.dp))
            Text("Une notification lui arrive tout de suite. Plus de mots dans l'onglet « Mots ».", fontSize = 12.sp, color = palette.textSecondary)
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CYCLE_NOTE_PRESETS.forEach { text ->
                    Surface(
                        onClick = {
                            if (!sending) {
                                sending = true
                                scope.launch {
                                    val ok = repository.sendPartnerNote(text)
                                    sending = false
                                    Toast.makeText(
                                        context,
                                        if (ok) "Envoyé 💜" else "Envoi impossible : vérifie Internet.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        },
                        shape = RoundedCornerShape(18.dp),
                        color = palette.accentSoft
                    ) {
                        Text(text, fontSize = 13.sp, color = palette.textPrimary, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                    }
                }
            }
        }
    }
}

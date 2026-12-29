package com.example.mikayala.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.mikayala.data.repository.MikayalaRepository
import com.example.mikayala.theme.MikayalaColors
import kotlinx.coroutines.launch

@Composable
fun SessionLostBanner(repository: MikayalaRepository) {
    val lost by repository.sessionLost.collectAsStateWithLifecycle()
    if (!lost) return
    val c = MikayalaColors
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    var code by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = c.surfaceElevated,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Session fermée : vos messages sont gardés et partiront après reconnexion.",
                color = c.textPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f)
            )
            TextButton(onClick = { open = true }) { Text("Reconnecter", color = c.accent) }
        }
    }
    if (open) AlertDialog(
        onDismissRequest = { if (!loading) open = false },
        title = { Text("Code de récupération") },
        text = {
            Column {
                Text("Entrez le code créé sur CE téléphone.")
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it.uppercase(); error = null },
                    placeholder = { Text("MIKA-XXXX-XXXX-XXXX") },
                    singleLine = true
                )
                error?.let { Text(it, color = c.danger, fontSize = 12.sp) }
            }
        },
        confirmButton = {
            TextButton(enabled = !loading, onClick = {
                loading = true
                scope.launch {
                    val (ok, message) = repository.reconnectWithRecoveryCode(code)
                    loading = false
                    if (ok) open = false else error = message ?: "Connexion impossible."
                }
            }) { Text(if (loading) "Connexion…" else "Reconnecter") }
        },
        dismissButton = { TextButton(enabled = !loading, onClick = { open = false }) { Text("Annuler") } }
    )
}

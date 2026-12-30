package com.example.mikayala.ui.components

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mikayala.data.repository.MikayalaRepository
import com.example.mikayala.theme.MikayalaColors
import kotlinx.coroutines.launch

@Composable
fun PartnerVibrationDialog(
    repository: MikayalaRepository,
    onDismiss: () -> Unit
) {
    val palette = MikayalaColors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sending by remember { mutableStateOf(false) }

    val options = remember {
        listOf(
            "2" to "2 fois",
            "3" to "3 fois",
            "4" to "4 fois",
            "long" to "En continu (30 s max)"
        )
    }

    AlertDialog(
        onDismissRequest = { if (!sending) onDismiss() },
        containerColor = palette.modal,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Vibration,
                contentDescription = null,
                tint = palette.accent,
                modifier = Modifier.size(28.dp)
            )
        },
        title = {
            Text(
                text = "Faire vibrer",
                color = palette.textPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Choisis le rythme de vibration sur le téléphone de ton ou ta partenaire :",
                    fontSize = 13.sp,
                    color = palette.textSecondary
                )
                options.forEach { (pattern, label) ->
                    Surface(
                        onClick = {
                            if (sending) return@Surface
                            sending = true
                            scope.launch {
                                val error = repository.vibratePartner(pattern)
                                sending = false
                                Toast.makeText(
                                    context,
                                    error ?: "Vibration envoyée",
                                    Toast.LENGTH_SHORT
                                ).show()
                                if (error == null) onDismiss()
                            }
                        },
                        enabled = !sending,
                        shape = RoundedCornerShape(14.dp),
                        color = palette.surfaceElevated,
                        border = BorderStroke(1.dp, palette.border),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("vibe_option_$pattern")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Vibration,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = label,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.textPrimary
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !sending,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Fermer", color = palette.textSecondary)
            }
        }
    )
}

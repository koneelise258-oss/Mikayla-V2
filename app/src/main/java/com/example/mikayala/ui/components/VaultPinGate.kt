package com.example.mikayala.ui.components

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withResumed
import com.example.mikayala.theme.MikayalaColors
import com.example.mikayala.util.BiometricHelper
import com.example.mikayala.util.VaultLock

/** Écran de déverrouillage du Coffre (code propre au coffre + empreinte si activée). */
@Composable
fun VaultUnlockScreen(onUnlocked: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val palette = MikayalaColors
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    var attempts by remember { mutableIntStateOf(0) }
    val bioPossible = remember { VaultLock.biometricEnabled(context) && BiometricHelper.isBiometricAvailable(context) }

    fun tryBiometric() {
        BiometricHelper.authenticate(context, onSuccess = onUnlocked, onError = { msg ->
            if (msg != "Utilisation du code PIN") Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        })
    }
    LaunchedEffect(Unit) { if (bioPossible) lifecycleOwner.lifecycle.withResumed { tryBiometric() } }

    Column(
        modifier = Modifier.fillMaxSize().padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.Lock,
            contentDescription = null,
            tint = palette.accent,
            modifier = Modifier.size(48.dp)
        )
        Spacer(Modifier.height(12.dp))
        Text("Coffre verrouillé", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary)
        Spacer(Modifier.height(6.dp))
        Text("Entre le code du coffre", fontSize = 13.sp, color = palette.textSecondary)
        Spacer(Modifier.height(20.dp))
        OutlinedTextField(
            value = pin,
            onValueChange = { v -> pin = v.filter { it.isDigit() }.take(8); error = false },
            singleLine = true,
            isError = error,
            label = { Text("Code") },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.widthIn(max = 280.dp).fillMaxWidth()
        )
        if (error) {
            Text("Code incorrect", color = palette.danger, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        }
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = {
                if (attempts >= 5) {
                    Toast.makeText(context, "Trop d'essais. Réessayez dans un instant.", Toast.LENGTH_SHORT).show()
                    return@Button
                }
                if (VaultLock.check(context, pin)) onUnlocked() else { error = true; attempts++; pin = "" }
            },
            enabled = pin.length >= 4,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.widthIn(max = 280.dp).fillMaxWidth()
        ) { Text("Ouvrir le coffre") }
        if (attempts >= 5) {
            LaunchedEffect(attempts) { kotlinx.coroutines.delay(30_000); attempts = 0 }
        }
        if (bioPossible) {
            TextButton(onClick = { tryBiometric() }) { Text("Utiliser l'empreinte") }
        }
    }
}

/**
 * Créer / changer / retirer le code du coffre.
 * Changer ou retirer un code existant demande d'abord l'ancien code.
 */
@Composable
fun VaultPinSettingsDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val palette = MikayalaColors
    val hadPin = remember { VaultLock.hasPin(context) }
    var current by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var useBio by remember { mutableStateOf(VaultLock.biometricEnabled(context)) }
    var message by remember { mutableStateOf<String?>(null) }

    @Composable
    fun pinField(label: String, value: String, onChange: (String) -> Unit) {
        OutlinedTextField(
            value = value,
            onValueChange = { v -> onChange(v.filter { it.isDigit() }.take(8)); message = null },
            singleLine = true,
            label = { Text(label) },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(24.dp), color = palette.modal, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    if (hadPin) "Code du coffre" else "Protéger le coffre",
                    fontSize = 18.sp, fontWeight = FontWeight.Bold, color = palette.textPrimary
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Code de 4 à 8 chiffres, demandé à chaque ouverture du coffre sur CE téléphone. Il est différent du code de l'application.",
                    fontSize = 12.sp, color = palette.textSecondary
                )
                Spacer(Modifier.height(14.dp))
                if (hadPin) pinField("Code actuel", current) { current = it }
                pinField(if (hadPin) "Nouveau code" else "Code", newPin) { newPin = it }
                pinField("Confirmer le code", confirm) { confirm = it }
                if (BiometricHelper.isBiometricAvailable(context)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Déverrouiller aussi avec l'empreinte", fontSize = 13.sp, color = palette.textPrimary, modifier = Modifier.weight(1f))
                        Switch(checked = useBio, onCheckedChange = { useBio = it })
                    }
                }
                message?.let {
                    Text(it, color = palette.danger, fontSize = 12.sp, textAlign = TextAlign.Start, modifier = Modifier.padding(top = 6.dp))
                }
                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = {
                        when {
                            hadPin && !VaultLock.check(context, current) -> message = "Code actuel incorrect"
                            !VaultLock.isValidFormat(newPin) -> message = "Le code doit faire 4 à 8 chiffres"
                            newPin != confirm -> message = "Les deux codes ne sont pas identiques"
                            else -> {
                                VaultLock.setPin(context, newPin)
                                VaultLock.setBiometricEnabled(context, useBio)
                                Toast.makeText(context, "Code du coffre enregistré", Toast.LENGTH_SHORT).show()
                                onDismiss()
                            }
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Enregistrer") }
                if (hadPin) {
                    TextButton(
                        onClick = {
                            if (VaultLock.check(context, current)) {
                                VaultLock.removePin(context)
                                Toast.makeText(context, "Code du coffre retiré", Toast.LENGTH_SHORT).show()
                                onDismiss()
                            } else message = "Entre le code actuel pour le retirer"
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Retirer le code", color = palette.danger) }
                }
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) { Text("Annuler") }
            }
        }
    }
}

package com.example.mikayala.ui.components

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.mikayala.theme.MikayalaColors
import com.example.mikayala.util.QRCodeGenerator
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val PAIRING_CODE_REGEX = Regex("^MIK-[A-Z0-9]{4}$")
private const val PAIRING_JOIN_ERROR_MESSAGE = "Code inconnu, déjà utilisé, ou pas de connexion."

/** Code de jumelage valide : "MIK-" suivi de 4 caractères alphanumériques. */
fun parsePairingCode(raw: String): String? =
    raw.trim().uppercase().takeIf { PAIRING_CODE_REGEX.matches(it) }

@Composable
fun PairingDialog(
    currentPairingCode: String,
    isAlreadyPaired: Boolean = false,
    onDismiss: () -> Unit,
    onJoinCouple: suspend (String) -> Boolean,
    onOpenOtherDevices: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val palette = MikayalaColors
    val scope = rememberCoroutineScope()

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Mon Code, 1 = Saisir, 2 = Scanner
    var inputCode by remember { mutableStateOf("") }
    var isJoining by remember { mutableStateOf(false) }
    var joinError by remember { mutableStateOf<String?>(null) }
    var isPairingSuccess by remember { mutableStateOf(false) }
    var scanAttemptKey by remember { mutableIntStateOf(0) }
    var lastScannedCode by remember { mutableStateOf<String?>(null) }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var cameraPermissionDenied by remember { mutableStateOf(false) }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        cameraPermissionDenied = !granted
    }

    // Re-vérifie la permission au retour des réglages système.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.CAMERA
                ) == PackageManager.PERMISSION_GRANTED
                hasCameraPermission = granted
                if (granted) cameraPermissionDenied = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(selectedTab, isAlreadyPaired) {
        if (!isAlreadyPaired && selectedTab == 2 && !hasCameraPermission && !cameraPermissionDenied) {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    fun attemptJoin(rawCode: String) {
        if (isAlreadyPaired || isJoining || isPairingSuccess) return
        val parsed = parsePairingCode(rawCode)
        if (parsed == null) {
            joinError = "Format invalide : attendu MIK-XXXX."
            return
        }
        isJoining = true
        joinError = null
        lastScannedCode = parsed
        scope.launch {
            val ok = try {
                onJoinCouple(parsed)
            } catch (_: Exception) {
                false
            }
            isJoining = false
            if (ok) {
                isPairingSuccess = true
            } else {
                joinError = PAIRING_JOIN_ERROR_MESSAGE
            }
        }
    }

    Dialog(onDismissRequest = { if (!isJoining) onDismiss() }) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = palette.modal,
            border = BorderStroke(0.5.dp, palette.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                            .background(palette.accentSoft),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Favorite,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(30.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Text(
                        text = "Jumelage Espace Couple",
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    Text(
                        text = if (isAlreadyPaired) {
                            "Votre espace couple est déjà relié."
                        } else {
                            "Reliez vos deux appareils pour synchroniser messages et souvenirs en direct."
                        },
                        fontSize = 12.sp,
                        color = palette.textSecondary,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(18.dp))

                    if (isAlreadyPaired) {
                        MyCodeSection(
                            code = currentPairingCode,
                            context = context
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = palette.surfaceElevated,
                            border = BorderStroke(0.5.dp, palette.border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Info,
                                    contentDescription = null,
                                    tint = palette.secondary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "Ce compte est déjà jumelé : un nouveau jumelage est désactivé pour protéger votre espace. Pour lier un autre téléphone ou une tablette, passez par « Autres appareils ».",
                                    fontSize = 12.sp,
                                    color = palette.textSecondary,
                                    lineHeight = 17.sp
                                )
                            }
                        }

                        if (onOpenOtherDevices != null) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Button(
                                onClick = onOpenOtherDevices,
                                colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("pairing_open_other_devices_button")
                            ) {
                                Text(
                                    text = "Ouvrir « Autres appareils »",
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White
                                )
                            }
                        }
                    } else {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = palette.surfaceElevated,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(modifier = Modifier.padding(4.dp)) {
                                TabButton(
                                    text = "Mon Code",
                                    selected = selectedTab == 0,
                                    enabled = !isJoining,
                                    onClick = {
                                        selectedTab = 0
                                        joinError = null
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("pairing_tab_my_code")
                                )
                                TabButton(
                                    text = "Saisir",
                                    selected = selectedTab == 1,
                                    enabled = !isJoining,
                                    onClick = {
                                        selectedTab = 1
                                        joinError = null
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("pairing_tab_input")
                                )
                                TabButton(
                                    text = "Scanner",
                                    selected = selectedTab == 2,
                                    enabled = !isJoining,
                                    onClick = {
                                        selectedTab = 2
                                        joinError = null
                                        lastScannedCode = null
                                        scanAttemptKey++
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("pairing_tab_scan")
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(20.dp))

                        when (selectedTab) {
                            0 -> MyCodeSection(
                                code = currentPairingCode,
                                context = context
                            )

                            1 -> {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    OutlinedTextField(
                                        value = inputCode,
                                        onValueChange = {
                                            inputCode = it.uppercase().take(8)
                                            joinError = null
                                        },
                                        enabled = !isJoining,
                                        label = { Text("Code du partenaire (ex. MIK-AB12)") },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(
                                            capitalization = KeyboardCapitalization.Characters
                                        ),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedBorderColor = palette.accent,
                                            unfocusedBorderColor = palette.border,
                                            focusedLabelColor = palette.accent,
                                            unfocusedLabelColor = palette.textSecondary,
                                            focusedTextColor = palette.textPrimary,
                                            unfocusedTextColor = palette.textPrimary,
                                            cursorColor = palette.accent
                                        ),
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("pairing_code_input")
                                    )

                                    if (joinError != null) {
                                        Spacer(modifier = Modifier.height(10.dp))
                                        Text(
                                            text = joinError.orEmpty(),
                                            fontSize = 12.sp,
                                            color = palette.danger,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.testTag("pairing_error_text")
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(16.dp))

                                    Button(
                                        onClick = { attemptJoin(inputCode) },
                                        enabled = !isJoining && inputCode.isNotBlank(),
                                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(50.dp)
                                            .testTag("pairing_submit_button")
                                    ) {
                                        if (isJoining) {
                                            CircularProgressIndicator(
                                                color = Color.White,
                                                strokeWidth = 2.dp,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Text(
                                                text = "Connexion en cours...",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.sp,
                                                color = Color.White
                                            )
                                        } else {
                                            Text(
                                                text = "Lier les deux appareils",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 15.sp,
                                                color = Color.White
                                            )
                                        }
                                    }
                                }
                            }

                            2 -> {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    when {
                                        hasCameraPermission -> {
                                            Box(
                                                modifier = Modifier
                                                    .size(220.dp)
                                                    .clip(RoundedCornerShape(20.dp))
                                                    .background(Color.Black)
                                                    .border(
                                                        2.dp,
                                                        palette.accent,
                                                        RoundedCornerShape(20.dp)
                                                    ),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                if (!isJoining && joinError == null && !isPairingSuccess) {
                                                    key(scanAttemptKey) {
                                                        QRScanner(
                                                            codeFilter = { parsePairingCode(it) != null },
                                                            onCodeScanned = { scanned ->
                                                                attemptJoin(scanned)
                                                            }
                                                        )
                                                    }
                                                } else if (isJoining) {
                                                    Column(
                                                        horizontalAlignment = Alignment.CenterHorizontally,
                                                        modifier = Modifier.padding(16.dp)
                                                    ) {
                                                        CircularProgressIndicator(
                                                            color = palette.accent,
                                                            strokeWidth = 3.dp,
                                                            modifier = Modifier.size(34.dp)
                                                        )
                                                        Spacer(modifier = Modifier.height(10.dp))
                                                        Text(
                                                            text = "Vérification de ${lastScannedCode.orEmpty()}...",
                                                            fontSize = 12.sp,
                                                            color = Color.White,
                                                            textAlign = TextAlign.Center
                                                        )
                                                    }
                                                } else {
                                                    Icon(
                                                        imageVector = Icons.Rounded.ErrorOutline,
                                                        contentDescription = "Erreur",
                                                        tint = palette.danger,
                                                        modifier = Modifier.size(48.dp)
                                                    )
                                                }
                                            }

                                            Spacer(modifier = Modifier.height(12.dp))

                                            if (joinError != null) {
                                                Text(
                                                    text = joinError.orEmpty(),
                                                    fontSize = 12.sp,
                                                    color = palette.danger,
                                                    textAlign = TextAlign.Center,
                                                    modifier = Modifier.testTag("pairing_scan_error_text")
                                                )
                                                Spacer(modifier = Modifier.height(10.dp))
                                                Button(
                                                    onClick = {
                                                        joinError = null
                                                        lastScannedCode = null
                                                        scanAttemptKey++
                                                    },
                                                    enabled = !isJoining,
                                                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                                                    shape = RoundedCornerShape(14.dp),
                                                    modifier = Modifier
                                                        .height(48.dp)
                                                        .testTag("pairing_rescan_button")
                                                ) {
                                                    Text("Réessayer le scan", color = Color.White)
                                                }
                                            } else if (!isJoining) {
                                                Text(
                                                    text = "Visez le code QR affiché sur le téléphone de votre partenaire (format MIK-XXXX).",
                                                    fontSize = 12.sp,
                                                    color = palette.textSecondary,
                                                    textAlign = TextAlign.Center
                                                )
                                            }
                                        }

                                        else -> {
                                            Surface(
                                                shape = RoundedCornerShape(20.dp),
                                                color = palette.surfaceElevated,
                                                border = BorderStroke(0.5.dp, palette.border),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(20.dp),
                                                    horizontalAlignment = Alignment.CenterHorizontally
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.CameraAlt,
                                                        contentDescription = null,
                                                        tint = palette.secondary,
                                                        modifier = Modifier.size(40.dp)
                                                    )
                                                    Spacer(modifier = Modifier.height(10.dp))
                                                    Text(
                                                        text = "La caméra est nécessaire pour scanner le code QR de votre partenaire.",
                                                        fontSize = 13.sp,
                                                        color = palette.textPrimary,
                                                        textAlign = TextAlign.Center
                                                    )
                                                    Spacer(modifier = Modifier.height(6.dp))
                                                    Text(
                                                        text = if (cameraPermissionDenied) {
                                                            "L’accès a été refusé. Autorisez la caméra dans les réglages de l’application."
                                                        } else {
                                                            "Accordez l’autorisation lorsque le système vous le demande."
                                                        },
                                                        fontSize = 12.sp,
                                                        color = palette.textSecondary,
                                                        textAlign = TextAlign.Center
                                                    )
                                                    Spacer(modifier = Modifier.height(14.dp))
                                                    Button(
                                                        onClick = {
                                                            val intent = Intent(
                                                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                                Uri.fromParts("package", context.packageName, null)
                                                            )
                                                            context.startActivity(intent)
                                                        },
                                                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                                                        shape = RoundedCornerShape(14.dp),
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .height(48.dp)
                                                            .testTag("pairing_open_settings_button")
                                                    ) {
                                                        Text("Ouvrir les réglages", color = Color.White)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    TextButton(
                        onClick = onDismiss,
                        enabled = !isJoining,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("pairing_close_button")
                    ) {
                        Text("Fermer", color = palette.textSecondary)
                    }
                }

                if (isPairingSuccess) {
                    HeartShowerOverlay(onFinished = onDismiss)
                }
            }
        }
    }
}

@Composable
private fun MyCodeSection(
    code: String,
    context: Context
) {
    val palette = MikayalaColors
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        PairingQrCode(code = code)

        Spacer(modifier = Modifier.height(16.dp))

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = palette.surfaceElevated,
            border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.5f)),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(enabled = code.isNotBlank()) {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("Code Jumelage", code))
                    Toast.makeText(context, "Code copié", Toast.LENGTH_SHORT).show()
                }
                .testTag("pairing_copy_code_card")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "CODE UNIQUE DE JUMELAGE",
                        fontSize = 10.sp,
                        color = palette.secondary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = code.ifBlank { "—" },
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 4.sp,
                        color = palette.accent,
                        fontFamily = FontFamily.Monospace
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = "Copier",
                    tint = palette.textPrimary
                )
            }
        }
    }
}

@Composable
private fun TabButton(
    text: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = MikayalaColors
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) palette.accent else Color.Transparent,
        modifier = modifier.heightIn(min = 48.dp)
    ) {
        Box(
            modifier = Modifier.padding(vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = text,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                color = if (selected) Color.White else palette.textSecondary
            )
        }
    }
}

@Composable
private fun PairingQrCode(code: String) {
    val palette = MikayalaColors
    val qrBitmap = remember(code) {
        if (code.isBlank()) null else QRCodeGenerator.generateQRCode(code, 512)
    }

    Box(
        modifier = Modifier
            .size(168.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White)
            .padding(10.dp),
        contentAlignment = Alignment.Center
    ) {
        if (qrBitmap != null) {
            Image(
                bitmap = qrBitmap.asImageBitmap(),
                contentDescription = "QR Code de jumelage",
                modifier = Modifier.fillMaxSize()
            )
        } else if (code.isBlank()) {
            Text(
                text = "Aucun code",
                fontSize = 12.sp,
                color = Color.DarkGray,
                textAlign = TextAlign.Center
            )
        } else {
            CircularProgressIndicator(
                color = palette.accent,
                modifier = Modifier.size(32.dp)
            )
        }
    }
}

@Composable
private fun HeartShowerOverlay(onFinished: () -> Unit) {
    val palette = MikayalaColors
    LaunchedEffect(Unit) {
        delay(2200)
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background.copy(alpha = 0.94f)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(24.dp)
        ) {
            Text(text = "💖", fontSize = 64.sp)
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Connectés pour toujours !",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = palette.accent,
                textAlign = TextAlign.Center
            )
            Text(
                text = "Espace couple synchronisé avec succès",
                fontSize = 12.sp,
                color = palette.textPrimary,
                textAlign = TextAlign.Center
            )
        }
    }
}

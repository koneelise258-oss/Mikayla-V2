package com.example.mikayala

import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import android.util.Log
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.mikayala.data.firebase.FirebaseAuthManager
import com.example.mikayala.data.repository.MikayalaRepository
import com.example.mikayala.theme.MikayalaColors
import com.example.mikayala.theme.MikayalaTheme
import com.example.mikayala.ui.screens.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

enum class AppNavigationState {
    SPLASH,
    AUTH,
    ONBOARDING,
    SET_FIRST_PASSWORD,
    LOCK,
    DECOY_CALCULATOR,
    MAIN_APP,
    ERROR
}

class MainActivity : FragmentActivity() {

    private lateinit var repository: MikayalaRepository
    private var startupError: String? = null

    private var pendingIntentExtras by mutableStateOf<Bundle?>(null)

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingIntentExtras = com.example.mikayala.util.IntentGuard.filter(this, intent.extras)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        Log.d("MikayalaStartup", "MainActivity.onCreate started")
        super.onCreate(savedInstanceState)
        pendingIntentExtras = com.example.mikayala.util.IntentGuard.filter(this, intent?.extras)
        enableEdgeToEdge()

        Log.d("MikayalaStartup", "Initializing repository...")
        try {
            repository = MikayalaRepository.getInstance(applicationContext)
            Log.d("MikayalaStartup", "Repository initialized successfully")
            
            Log.d("MikayalaStartup", "Creating notification channels...")
            com.example.mikayala.util.NotificationHelper.createNotificationChannels(applicationContext)
            Log.d("MikayalaStartup", "Notification channels created")

            // Synchronisation systématique du jeton FCM au démarrage (fond / restauré)
            repository.syncPendingPushToken()

            // Demande de permission pour les notifications sous Android 13+ (API 33+)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 101)
                }
            }
        } catch (e: Throwable) {
            Log.e("MikayalaStartup", "CRITICAL ERROR during initialization: ${e.message}", e)
            startupError = "${e.javaClass.simpleName}: ${e.message}"
        }

        Log.d("MikayalaStartup", "Setting content view...")
        setContent {
            val userSettings = if (::repository.isInitialized) {
                repository.userSettings.collectAsState().value
            } else {
                com.example.mikayala.data.model.UserSettingsEntity() // Default fallback
            }
            val firebaseUser by remember { FirebaseAuthManager.authStateFlow() }
                .collectAsStateWithLifecycle(initialValue = FirebaseAuthManager.currentUser())

            // Anti-capture d'écran (et contenu masqué dans les applications récentes) : FLAG_SECURE réel
            val secureScreen = userSettings.antiScreenshotEnabled || userSettings.screenBlurOnSwitch
            androidx.compose.runtime.LaunchedEffect(secureScreen) {
                if (secureScreen) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
                else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
            }

            MikayalaTheme(
                darkTheme = if (userSettings.followSystemTheme) androidx.compose.foundation.isSystemInDarkTheme() else userSettings.isDarkMode,
                accentTheme = userSettings.accentTheme,
                fontPreference = userSettings.fontFamilyPreference,
                fontSizeScale = userSettings.fontSizeScale
            ) {
                var navigationState by remember { 
                    mutableStateOf(if (startupError != null) AppNavigationState.ERROR else AppNavigationState.SPLASH) 
                }

                // En mode Firebase, aucun écran protégé n'est composé sans session Google active
                LaunchedEffect(userSettings.backendProvider, firebaseUser?.uid) {
                    if (userSettings.backendProvider == "firebase" && firebaseUser == null &&
                        navigationState in listOf(
                            AppNavigationState.MAIN_APP,
                            AppNavigationState.ONBOARDING,
                            AppNavigationState.SET_FIRST_PASSWORD,
                            AppNavigationState.LOCK
                        )
                    ) {
                        navigationState = AppNavigationState.AUTH
                    }
                }

                // Verrouillage automatique (Paramètres > Confidentialité > Délai de verrouillage) :
                // 0 = immédiat, 60/300… secondes, -1 = désactivé. Actif seulement si un code PIN existe.
                val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
                val backgroundSince = remember { longArrayOf(0L) }
                androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
                    val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                        when (event) {
                            androidx.lifecycle.Lifecycle.Event.ON_STOP -> {
                                backgroundSince[0] = System.currentTimeMillis()
                                com.example.mikayala.util.AppForeground.isResumed = false
                                repository.onAppBackground()
                            }
                            androidx.lifecycle.Lifecycle.Event.ON_START -> {
                                // Retour au premier plan : présence + récupération de tout ce qui est arrivé
                                com.example.mikayala.util.AppForeground.isResumed = true
                                repository.onAppForeground()
                                val s = repository.userSettings.value
                                val since = backgroundSince[0]
                                backgroundSince[0] = 0L
                                if (since > 0L && navigationState == AppNavigationState.MAIN_APP &&
                                    s.hasLocalPassword && s.lockTimeoutSeconds >= 0 &&
                                    System.currentTimeMillis() - since >= maxOf(s.lockTimeoutSeconds * 1000L, 5_000L) // « immédiat » = 5 s de grâce (sélecteur de photo, caméra)
                                ) {
                                    navigationState = AppNavigationState.LOCK
                                }
                            }
                            else -> {}
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }

                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MikayalaColors.background
                ) {
                    Crossfade(targetState = navigationState, label = "main_navigation_crossfade") { state ->
                        when (state) {
                            AppNavigationState.ERROR -> {
                                Box(
                                    modifier = Modifier.fillMaxSize().padding(24.dp).background(Color.Black),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(
                                            "Désolé, Mikayla n'a pas pu démarrer ⚠️",
                                            color = Color.White,
                                            fontSize = 20.sp,
                                            textAlign = TextAlign.Center,
                                            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                                        )
                                        Spacer(modifier = Modifier.height(16.dp))
                                        Text(
                                            startupError ?: "Erreur d'initialisation inconnue",
                                            color = Color.LightGray,
                                            fontSize = 14.sp,
                                            textAlign = TextAlign.Center
                                        )
                                        Spacer(modifier = Modifier.height(24.dp))
                                        Text(
                                            "Veuillez vérifier votre connexion ou les clés API.",
                                            color = Color.Gray,
                                            fontSize = 12.sp,
                                            textAlign = TextAlign.Center
                                        )
                                    }
                                }
                            }
                            AppNavigationState.SPLASH -> {
                                SplashScreen(
                                    onSplashFinished = {
                                        lifecycleScope.launch {
                                            try {
                                                if (repository.isFirebaseMode() && repository.getCurrentUserId().isEmpty()) {
                                                    withTimeoutOrNull(3500L) {
                                                        repository.attemptFirebaseAutoSignIn()
                                                    }
                                                }
                                                if (repository.getCurrentUserId().isEmpty()) {
                                                    navigationState = AppNavigationState.AUTH
                                                } else {
                                                    if (repository.activeCoupleSpace.value.isPaired) {
                                                        lifecycleScope.launch {
                                                            runCatching { repository.findExistingCoupleSpace() }
                                                        }
                                                    } else {
                                                        withTimeoutOrNull(4500L) {
                                                            repository.findExistingCoupleSpace()
                                                        }
                                                    }
                                                    val coupleSpace = repository.activeCoupleSpace.value
                                                    val currentSettings = repository.userSettings.value
                                                    navigationState = if (coupleSpace.isPaired) {
                                                        when {
                                                            currentSettings.hasLocalPassword && currentSettings.pinCode.isNotEmpty() -> AppNavigationState.LOCK
                                                            !currentSettings.hasCompletedPairingSetup || currentSettings.pinCode.isEmpty() -> AppNavigationState.SET_FIRST_PASSWORD
                                                            else -> AppNavigationState.MAIN_APP
                                                        }
                                                    } else {
                                                        AppNavigationState.ONBOARDING
                                                    }
                                                }
                                            } catch (e: Throwable) {
                                                Log.w("MikayalaStartup", "Splash transition fallback: ${e.message}")
                                                navigationState = if (repository.getCurrentUserId().isEmpty()) {
                                                    AppNavigationState.AUTH
                                                } else {
                                                    AppNavigationState.ONBOARDING
                                                }
                                            }
                                        }
                                    }
                                )
                            }
                            AppNavigationState.AUTH -> {
                                AuthScreen(
                                    repository = repository,
                                    onAuthSuccess = {
                                        lifecycleScope.launch {
                                            repository.findExistingCoupleSpace()
                                            val coupleSpace = repository.activeCoupleSpace.value
                                            val userSettings = repository.userSettings.value
                                            if (coupleSpace.isPaired) {
                                                if (userSettings.hasLocalPassword && userSettings.pinCode.isNotEmpty()) {
                                                    navigationState = AppNavigationState.LOCK
                                                } else if (!userSettings.hasCompletedPairingSetup) {
                                                    navigationState = AppNavigationState.SET_FIRST_PASSWORD
                                                } else {
                                                    navigationState = AppNavigationState.MAIN_APP
                                                }
                                            } else {
                                                navigationState = AppNavigationState.ONBOARDING
                                            }
                                        }
                                    }
                                )
                            }
                            AppNavigationState.SET_FIRST_PASSWORD -> {
                                SetFirstPasswordScreen(
                                    repository = repository,
                                    onPasswordSet = {
                                        val couple = repository.activeCoupleSpace.value
                                        if (couple.isPaired) {
                                            navigationState = AppNavigationState.MAIN_APP
                                        } else {
                                            navigationState = AppNavigationState.ONBOARDING
                                        }
                                    },
                                    onSkipPassword = {
                                        val couple = repository.activeCoupleSpace.value
                                        if (couple.isPaired) {
                                            navigationState = AppNavigationState.MAIN_APP
                                        } else {
                                            navigationState = AppNavigationState.ONBOARDING
                                        }
                                    }
                                )
                            }
                            AppNavigationState.LOCK -> {
                                SecurityLockScreen(
                                    repository = repository,
                                    onUnlockSuccess = {
                                        lifecycleScope.launch {
                                            if (repository.activeCoupleSpace.value.isPaired) {
                                                lifecycleScope.launch { repository.findExistingCoupleSpace() }
                                            } else {
                                                repository.findExistingCoupleSpace()
                                            }
                                            val coupleSpace = repository.activeCoupleSpace.value
                                            if (repository.getCurrentUserId().isEmpty()) {
                                                navigationState = AppNavigationState.AUTH
                                            } else if (!coupleSpace.isPaired) {
                                                navigationState = AppNavigationState.ONBOARDING
                                            } else {
                                                navigationState = AppNavigationState.MAIN_APP
                                            }
                                        }
                                    },
                                    onDecoyTriggered = {
                                        navigationState = AppNavigationState.DECOY_CALCULATOR
                                    }
                                )
                            }
                            AppNavigationState.DECOY_CALCULATOR -> {
                                DecoyCalculatorScreen(
                                    onExitDecoy = {
                                        navigationState = AppNavigationState.LOCK
                                    }
                                )
                            }
                            AppNavigationState.MAIN_APP -> {
                                val coupleSpace by repository.activeCoupleSpace.collectAsState()
                                val fbSessionOk = userSettings.backendProvider != "firebase" || firebaseUser != null
                                if (!fbSessionOk) {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        androidx.compose.material3.CircularProgressIndicator(
                                            color = MikayalaColors.accent
                                        )
                                    }
                                    LaunchedEffect(Unit) {
                                        navigationState = AppNavigationState.AUTH
                                    }
                                } else if (!coupleSpace.isPaired) {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        androidx.compose.material3.CircularProgressIndicator(
                                            color = MikayalaColors.secondary
                                        )
                                    }
                                    LaunchedEffect(Unit) {
                                        navigationState = AppNavigationState.ONBOARDING
                                    }
                                } else {
                                    key(firebaseUser?.uid ?: "supabase") {
                                        MainDashboardScreen(
                                            repository = repository,
                                            pendingIntentExtras = pendingIntentExtras,
                                            onClearIntentExtras = { pendingIntentExtras = null },
                                            onLockApp = {
                                                val currentSettings = repository.userSettings.value
                                                if (currentSettings.hasLocalPassword && currentSettings.pinCode.isNotEmpty()) {
                                                    navigationState = AppNavigationState.LOCK
                                                } else {
                                                    android.widget.Toast.makeText(this@MainActivity, "Aucun code PIN configuré", android.widget.Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                            AppNavigationState.ONBOARDING -> {
                                OnboardingScreen(
                                    repository = repository,
                                    onCompleteOnboarding = {
                                        lifecycleScope.launch {
                                            repository.findExistingCoupleSpace()
                                            val coupleSpace = repository.activeCoupleSpace.value
                                            val userSettings = repository.userSettings.value
                                            if (coupleSpace.isPaired) {
                                                if (userSettings.hasLocalPassword && userSettings.pinCode.isNotEmpty()) {
                                                    navigationState = AppNavigationState.LOCK
                                                } else if (!userSettings.hasCompletedPairingSetup) {
                                                    navigationState = AppNavigationState.SET_FIRST_PASSWORD
                                                } else {
                                                    navigationState = AppNavigationState.MAIN_APP
                                                }
                                            } else {
                                                navigationState = AppNavigationState.ONBOARDING
                                            }
                                        }
                                    },
                                    onBackToApp = null
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.BhavnaAiService
import com.example.data.BhavnaRepository
import com.example.data.LocalPreferencesStore
import com.example.device.DeviceController
import com.example.firebase.configureAppCheck
import com.example.ui.auth.AuthScreen
import com.example.ui.home.BhavnaHomeScreen
import com.example.ui.theme.BhavnaTheme
import com.example.ui.theme.OrbColorTheme
import com.example.voice.VoiceEngine
import com.example.viewmodel.BhavnaViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure App Check with launch intent before any UI, ViewModels, or Firebase calls.
        configureAppCheck(this, intent)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )

        setContent {
            BhavnaAppRoot()
        }
    }
}

@Composable
fun BhavnaAppRoot() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        BhavnaTheme(orbColorTheme = OrbColorTheme.EMERALD_PULSE) {
            AuthScreen(
                onAuthSuccess = {
                    currentUser = Firebase.auth.currentUser
                }
            )
        }
    } else {
        val uid = user.uid
        key(uid) {
            val viewModel: BhavnaViewModel = viewModel(
                key = uid,
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY]) {
                            "APPLICATION_KEY missing from CreationExtras"
                        }
                        val databaseId = app.getString(R.string.firestore_database_id)
                        val db = FirebaseFirestore.getInstance(databaseId)
                        BhavnaViewModel(
                            savedStateHandle = createSavedStateHandle(),
                            repository = BhavnaRepository(db = db),
                            localPrefs = LocalPreferencesStore(app),
                            aiService = BhavnaAiService(),
                            voiceEngine = VoiceEngine(app),
                            deviceController = DeviceController(app),
                            currentUserId = uid,
                            userDisplayName = user.displayName,
                            userEmail = user.email,
                            userPhotoUrl = user.photoUrl?.toString()
                        )
                    }
                }
            )

            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            BhavnaTheme(orbColorTheme = uiState.profile.resolvedOrbTheme) {
                BhavnaHomeScreen(
                    viewModel = viewModel,
                    userEmail = user.email.orEmpty()
                )
            }
        }
    }
}

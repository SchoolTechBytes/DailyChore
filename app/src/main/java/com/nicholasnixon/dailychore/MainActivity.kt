package com.nicholasnixon.dailychore

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nicholasnixon.dailychore.ui.DailyChoreApp
import com.nicholasnixon.dailychore.ui.screens.SignInScreen
import com.nicholasnixon.dailychore.ui.theme.DailyChoreTheme
import com.nicholasnixon.dailychore.viewmodel.AuthViewModel

/**
 * The single Activity. It sets up the theme, then acts as a gate:
 * - nobody signed in → the sign-in screen
 * - parent signed in → DailyChoreApp (the bottom bar and the three screens)
 * When Firebase reports a sign-in or sign-out, authState changes and Compose swaps the screen.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DailyChoreTheme {
                val authViewModel: AuthViewModel = viewModel(factory = AuthViewModel.Factory)
                val authState by authViewModel.uiState.collectAsStateWithLifecycle()

                if (authState.isSignedIn) {
                    DailyChoreApp(
                        signedInEmail = authState.email,
                        onSignOut = authViewModel::signOut
                    )
                } else {
                    // Scaffold gives the background colour and the padding around the status bar.
                    // imePadding moves the content up when the keyboard opens.
                    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                        SignInScreen(
                            state = authState,
                            onSignIn = authViewModel::signIn,
                            onTyping = authViewModel::clearError,
                            modifier = Modifier
                                .padding(innerPadding)
                                .consumeWindowInsets(innerPadding)
                                .imePadding()
                        )
                    }
                }
            }
        }
    }
}

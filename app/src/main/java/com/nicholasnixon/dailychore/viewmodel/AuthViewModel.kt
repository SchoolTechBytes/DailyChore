package com.nicholasnixon.dailychore.viewmodel

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.nicholasnixon.dailychore.DailyChoreApplication
import com.nicholasnixon.dailychore.R
import com.nicholasnixon.dailychore.data.repository.AuthRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Everything the sign-in gate and the Account card need to draw. */
data class AuthUiState(
    val isSignedIn: Boolean = false,
    val email: String? = null,
    // True while we wait for Firebase: the screen shows a spinner and disables the button.
    val isSigningIn: Boolean = false,
    // A string resource id (R.string...), so the text lives in strings.xml. null = no error.
    @param:StringRes val errorMessage: Int? = null
)

/**
 * Turns a Firebase Auth exception into a friendly message (a string resource id).
 * Used by sign-in and by "Forgot PIN?" (ChoreViewModel).
 * Wrong email and wrong password get the SAME message on purpose: saying "no such user"
 * would tell a stranger which emails have accounts.
 */
@StringRes
fun authErrorMessage(error: Exception): Int = when (error) {
    is FirebaseAuthInvalidCredentialsException,
    is FirebaseAuthInvalidUserException -> R.string.sign_in_error_wrong
    is FirebaseNetworkException -> R.string.sign_in_error_network
    is FirebaseTooManyRequestsException -> R.string.sign_in_error_too_many
    else -> R.string.sign_in_error_other
}

/**
 * Handles signing in and out. Kept separate from ChoreViewModel because sign-in has
 * nothing to do with chores.
 */
class AuthViewModel(private val authRepository: AuthRepository) : ViewModel() {

    // Start from the user Firebase saved last time, so a signed-in parent never sees
    // the sign-in screen flash up when the app starts.
    private val _uiState = MutableStateFlow(
        authRepository.currentUser.let { AuthUiState(isSignedIn = it != null, email = it?.email) }
    )
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    init {
        // Keep the state in step with Firebase (sign-in, sign-out, or a session that expired).
        viewModelScope.launch {
            authRepository.signedInUser.collect { user ->
                _uiState.update { it.copy(isSignedIn = user != null, email = user?.email) }
            }
        }
    }

    fun signIn(email: String, password: String) {
        if (email.isBlank() || password.isEmpty()) {
            _uiState.update { it.copy(errorMessage = R.string.sign_in_error_empty) }
            return
        }
        _uiState.update { it.copy(isSigningIn = true, errorMessage = null) }
        // trim(): a space typed by accident after the email would otherwise fail.
        authRepository.signIn(email.trim(), password) { error ->
            // On success the AuthStateListener sets isSignedIn; here we only stop the spinner.
            _uiState.update { it.copy(isSigningIn = false, errorMessage = error?.let(::authErrorMessage)) }
        }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun signOut() = authRepository.signOut()

    /** Same factory pattern as ChoreViewModel ("Create ViewModels with dependencies"). */
    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as DailyChoreApplication
                AuthViewModel(app.authRepository)
            }
        }
    }
}

package com.nicholasnixon.dailychore.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nicholasnixon.dailychore.R
import com.nicholasnixon.dailychore.ui.theme.DailyChoreTheme
import com.nicholasnixon.dailychore.viewmodel.AuthUiState

/**
 * Shown in front of the whole app until the parent signs in.
 * There is no "create account" button: the parent account is added in the Firebase console.
 *
 * The typed email/password live here (rememberSaveable keeps them on rotation; the password
 * is not saved anywhere else). The ViewModel does the actual sign-in.
 */
@Composable
fun SignInScreen(
    state: AuthUiState,
    onSignIn: (email: String, password: String) -> Unit,
    onTyping: () -> Unit,
    modifier: Modifier = Modifier
) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }

    fun submit() {
        if (!state.isSigningIn) onSignIn(email, password)
    }

    // Same layout trick as PinScreen: centred, but scrolls if it doesn't fit (landscape, keyboard).
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text("🏠", style = MaterialTheme.typography.displaySmall)
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
            Text(
                stringResource(R.string.sign_in_subtitle),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(24.dp))

            // widthIn keeps the fields a sensible width on tablets / landscape.
            val fieldModifier = Modifier.fillMaxWidth().widthIn(max = 400.dp)
            OutlinedTextField(
                value = email,
                onValueChange = { email = it; onTyping() },
                label = { Text(stringResource(R.string.sign_in_email)) },
                singleLine = true,
                // Email keyboard (has @), and the Enter key moves to the password field.
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                isError = state.errorMessage != null,
                modifier = fieldModifier
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = password,
                onValueChange = { password = it; onTyping() },
                label = { Text(stringResource(R.string.sign_in_password)) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                // Enter on the keyboard signs in, like pressing the button.
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                isError = state.errorMessage != null,
                modifier = fieldModifier
            )
            Spacer(Modifier.height(12.dp))
            // Always takes up space, so the button doesn't jump when an error appears.
            Text(
                text = state.errorMessage?.let { stringResource(it) } ?: "",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium
            )
            Spacer(Modifier.height(12.dp))
            Button(onClick = ::submit, enabled = !state.isSigningIn, modifier = fieldModifier) {
                if (state.isSigningIn) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    Text(stringResource(R.string.sign_in_button))
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun SignInScreenPreview() {
    DailyChoreTheme {
        SignInScreen(state = AuthUiState(), onSignIn = { _, _ -> }, onTyping = {})
    }
}

@Preview(showBackground = true)
@Composable
private fun SignInScreenErrorPreview() {
    DailyChoreTheme {
        SignInScreen(
            state = AuthUiState(errorMessage = R.string.sign_in_error_wrong),
            onSignIn = { _, _ -> },
            onTyping = {}
        )
    }
}

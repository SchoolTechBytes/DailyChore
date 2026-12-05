package com.nicholasnixon.dailychore.data.repository

import com.google.firebase.Firebase
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/**
 * The only class that talks to Firebase Authentication.
 * Screens and ViewModels use this instead of calling Firebase directly, the same way
 * ChoreRepository hides Firestore from them.
 *
 * Firebase saves the signed-in user on the device, so after a restart [currentUser]
 * is already set and the parent doesn't have to sign in again.
 */
class AuthRepository(private val auth: FirebaseAuth = Firebase.auth) {

    /** Who is signed in right now (null = nobody). */
    val currentUser: FirebaseUser? get() = auth.currentUser

    /**
     * Sends the current user every time someone signs in or out.
     *
     * callbackFlow turns a "call me back when something happens" listener into a Flow.
     * An AuthStateListener is called once straight away, and again on every sign-in/sign-out.
     * awaitClose runs when nobody collects the Flow any more: we remove the listener there,
     * so Firebase doesn't keep calling into a screen that is gone.
     */
    val signedInUser: Flow<FirebaseUser?> = callbackFlow {
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            trySend(firebaseAuth.currentUser)
        }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }

    /**
     * Checks the email and password with Firebase (this needs the internet).
     * [onResult] gets null when it worked, or the exception that explains why not.
     * Pattern from firebase.google.com: "Authenticate with Firebase using Password-Based Accounts on Android".
     */
    fun signIn(email: String, password: String, onResult: (Exception?) -> Unit) {
        auth.signInWithEmailAndPassword(email, password)
            .addOnCompleteListener { task -> onResult(task.exception) }
    }

    /**
     * Checks the parent's password again WITHOUT signing out (Firebase calls this
     * "re-authenticating"). Used by "Forgot PIN?". [onResult] gets null if it was right.
     */
    fun checkPassword(password: String, onResult: (Exception?) -> Unit) {
        val user = auth.currentUser
        val email = user?.email
        if (user == null || email == null) {
            onResult(IllegalStateException("Not signed in"))
            return
        }
        user.reauthenticate(EmailAuthProvider.getCredential(email, password))
            .addOnCompleteListener { task -> onResult(task.exception) }
    }

    /** Forgets the saved user on this device. The AuthStateListener above then sends null. */
    fun signOut() = auth.signOut()
}

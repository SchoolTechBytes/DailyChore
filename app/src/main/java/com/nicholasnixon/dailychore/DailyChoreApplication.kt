package com.nicholasnixon.dailychore

import android.app.Application
import com.nicholasnixon.dailychore.data.repository.AuthRepository
import com.nicholasnixon.dailychore.data.repository.ChoreRepository
import com.nicholasnixon.dailychore.data.repository.FirestoreChoreRepository
import com.nicholasnixon.dailychore.data.repository.PinRepository

/**
 * Android creates this object once, before any screen, and keeps it for as long as the app runs.
 * That makes it a good home for things the whole app shares, like the repositories.
 * (Registered in AndroidManifest.xml with android:name=".DailyChoreApplication".)
 *
 * `by lazy` means each value is only created the first time something asks for it.
 *
 * The data lives in Cloud Firestore (see FirestoreChoreRepository).
 */
class DailyChoreApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        // Module 2 kept the data in a Room database file on the phone. Module 3 uses the cloud,
        // so delete that old file if it's still there (does nothing if it isn't).
        deleteDatabase("daily_chore.db")
    }

    val authRepository: AuthRepository by lazy { AuthRepository() }

    // The type is the interface (ChoreRepository); the object is the Firestore version.
    val repository: ChoreRepository by lazy { FirestoreChoreRepository(authRepository) }

    // The PIN stays on this device only (it isn't in the cloud).
    val pinRepository: PinRepository by lazy { PinRepository(this) }
}

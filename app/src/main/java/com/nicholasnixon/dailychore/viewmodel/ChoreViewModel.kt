package com.nicholasnixon.dailychore.viewmodel

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.nicholasnixon.dailychore.DailyChoreApplication
import com.nicholasnixon.dailychore.R
import com.nicholasnixon.dailychore.data.model.Chore
import com.nicholasnixon.dailychore.data.model.RemoteChange
import com.nicholasnixon.dailychore.data.model.Reward
import com.nicholasnixon.dailychore.data.repository.ChoreRepository
import com.nicholasnixon.dailychore.data.repository.PinRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Sits between the screens and the repositories.
 * - It survives screen rotation, so data isn't reloaded every time the phone turns.
 * - Screens read [uiState] and call the action functions below; they never touch storage.
 *
 * @param checkPassword checks the parent account password (AuthRepository.checkPassword in the
 *        app). It's passed in as a function so tests can give a fake one without Firebase.
 */
@OptIn(ExperimentalCoroutinesApi::class) // for flatMapLatest
class ChoreViewModel(
    private val repository: ChoreRepository,
    private val pinRepository: PinRepository,
    private val checkPassword: (password: String, onResult: (Exception?) -> Unit) -> Unit
) : ViewModel() {

    /** Today's date. When it changes (midnight), the "done today" list switches to the new day. */
    private val today = MutableStateFlow(repository.today())

    /** Parent lock. Starts locked every time the app starts. */
    private data class LockState(val hasPin: Boolean, val isUnlocked: Boolean)
    private val lock = MutableStateFlow(LockState(hasPin = pinRepository.hasPin(), isUnlocked = false))

    /**
     * combine: whenever any of the 5 streams changes, build a new ChoreUiState.
     * flatMapLatest: whenever `today` changes, stop watching the old day's ticks and
     * start watching the new day's (that's what makes ticks reset at midnight).
     * stateIn: turns it into a StateFlow (always has a current value) that Compose can watch.
     * WhileSubscribed(5_000): stop the Firestore listeners 5 seconds after no screen is watching.
     */
    val uiState: StateFlow<ChoreUiState> = combine(
        repository.chores,
        repository.rewards,
        repository.balance,
        today.flatMapLatest { date -> repository.completedIdsOn(date) },
        lock
    ) { chores, rewards, balance, doneIds, lock ->
        ChoreUiState(
            chores = chores,
            rewards = rewards,
            balance = balance,
            completedTodayIds = doneIds,
            hasPin = lock.hasPin,
            isParentUnlocked = lock.isUnlocked
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ChoreUiState(hasPin = pinRepository.hasPin())
    )

    // A short message for the user (e.g. "Not enough points"). null = nothing to show.
    // The private Mutable version can be changed here; screens only get the read-only one.
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    init {
        // Check the date once a minute while the app is open, so ticks reset just after midnight.
        // (MutableStateFlow ignores setting the same value, so nothing reloads until the day changes.)
        viewModelScope.launch {
            while (isActive) {
                delay(60_000)
                refreshDate()
            }
        }
        // Show problems from the cloud database (a refused save, a failed listener) as a snackbar.
        viewModelScope.launch {
            repository.errors.collect { _message.value = it }
        }
    }

    /**
     * Changes made on another device or in the Firebase console (Stage 4 notifications).
     * Passed straight through from the repository; the screen collects it only while it's
     * visible, so the Firestore listeners stop when the app goes to the background.
     */
    val remoteChanges: Flow<List<RemoteChange>> = repository.remoteChanges

    fun clearMessage() {
        _message.value = null
    }

    /** Re-reads today's date (also called when the app comes back to the foreground). */
    fun refreshDate() {
        today.value = repository.today()
    }

    // --- Chore & reward actions ---
    // These return straight away: the repository saves on the phone first and sends the change
    // to the cloud in the background, so there's nothing to wait for here.

    /** Ticks a chore if it isn't done today, un-ticks it if it is. */
    fun toggleChore(chore: Chore) {
        if (chore.id in uiState.value.completedTodayIds) repository.undoChore(chore)
        else repository.completeChore(chore)
    }

    fun addChore(title: String, points: Int) {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty() || points <= 0) return
        repository.addChore(cleanTitle, points)
    }

    /** Saves a new title/points for an existing chore. Points already earned don't change. */
    fun updateChore(chore: Chore, title: String, points: Int) {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty() || points <= 0) return
        repository.updateChore(chore.copy(title = cleanTitle, points = points))
    }

    fun deleteChore(chore: Chore) = repository.deleteChore(chore)

    fun addReward(title: String, cost: Int) {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty() || cost <= 0) return
        repository.addReward(cleanTitle, cost)
    }

    fun updateReward(reward: Reward, title: String, cost: Int) {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty() || cost <= 0) return
        repository.updateReward(reward.copy(title = cleanTitle, cost = cost))
    }

    fun deleteReward(reward: Reward) = repository.deleteReward(reward)

    // viewModelScope.launch starts a coroutine, because redeemReward is a suspend function
    // (it waits for the mutex and reads the balance). It's cancelled if the ViewModel is destroyed.
    fun redeemReward(reward: Reward) {
        viewModelScope.launch {
            val worked = repository.redeemReward(reward)
            _message.value =
                if (worked) "Enjoy: ${reward.title}!" else "Not enough points for ${reward.title}"
        }
    }

    // --- Parent PIN ---

    /** Saves a new PIN (first-time setup) and opens the Parent screen. */
    fun createPin(pin: String) {
        if (!isValidPin(pin)) return
        pinRepository.setPin(pin)
        lock.value = LockState(hasPin = true, isUnlocked = true)
    }

    /** @return true and unlocks the Parent screen if [pin] is right; false if it's wrong. */
    fun unlockParent(pin: String): Boolean {
        val correct = pinRepository.checkPin(pin)
        if (correct) lock.update { it.copy(isUnlocked = true) }
        return correct
    }

    /** @return true if the PIN was changed; false if [currentPin] was wrong or [newPin] invalid. */
    fun changePin(currentPin: String, newPin: String): Boolean {
        if (!isValidPin(newPin) || !pinRepository.checkPin(currentPin)) return false
        pinRepository.setPin(newPin)
        _message.value = "PIN changed"
        return true
    }

    fun lockParent() {
        lock.update { it.copy(isUnlocked = false) }
    }

    /**
     * "Forgot PIN?": if [password] is the parent account's password, clears the PIN on THIS
     * device only, so the PIN screen asks for a new one. No chores, rewards or points are
     * deleted (the data is shared in the cloud, so a reset must not wipe it).
     * [onResult] gets null on success, or a string resource id explaining what went wrong.
     */
    fun resetPin(password: String, onResult: (errorRes: Int?) -> Unit) {
        if (password.isEmpty()) {
            onResult(R.string.reset_pin_error_empty)
            return
        }
        checkPassword(password) { error ->
            if (error == null) {
                pinRepository.clearPin()
                lock.value = LockState(hasPin = false, isUnlocked = false)
                _message.value = "PIN cleared. Create a new PIN."
            }
            onResult(error?.let(::resetErrorMessage))
        }
    }

    // Here the email is known, so "wrong email or password" means the password is wrong.
    @StringRes
    private fun resetErrorMessage(error: Exception): Int {
        val res = authErrorMessage(error)
        return if (res == R.string.sign_in_error_wrong) R.string.reset_pin_error_wrong else res
    }

    private fun isValidPin(pin: String) = pin.length == PIN_LENGTH && pin.all { it.isDigit() }

    /**
     * Our ViewModel needs repositories passed in, which Android can't do by itself.
     * This factory tells it how: get our Application object and use its repositories.
     * Pattern from developer.android.com: "Create ViewModels with dependencies".
     */
    companion object {
        const val PIN_LENGTH = 4

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as DailyChoreApplication
                ChoreViewModel(app.repository, app.pinRepository, app.authRepository::checkPassword)
            }
        }
    }
}

package com.nicholasnixon.dailychore.viewmodel

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.nicholasnixon.dailychore.R
import com.nicholasnixon.dailychore.data.FakeChoreRepository
import com.nicholasnixon.dailychore.data.model.RemoteChange
import com.nicholasnixon.dailychore.data.model.Reward
import com.nicholasnixon.dailychore.data.repository.PinRepository
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Date

/**
 * Checks the ViewModel against the in-memory FakeChoreRepository and a test-only PIN file.
 * Runs on an emulator/device (PinRepository needs Android's SharedPreferences).
 */
@RunWith(AndroidJUnit4::class)
class ChoreViewModelTest {

    private lateinit var repository: FakeChoreRepository
    private lateinit var pins: PinRepository
    private lateinit var vm: ChoreViewModel
    private var now = Date() // fake clock

    // Pretend parent account: "secret" is the right password. Anything else fails the way
    // Firebase does for a wrong password.
    private val fakeCheckPassword: (String, (Exception?) -> Unit) -> Unit = { password, onResult ->
        onResult(if (password == "secret") null else FirebaseAuthInvalidCredentialsException("ERROR_WRONG_PASSWORD", "wrong"))
    }

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        repository = FakeChoreRepository(clock = { now })
        pins = PinRepository(context, prefsName = "pin_vm_test").also { it.clearPin() }
        // viewModelScope uses the main thread, so create the ViewModel there.
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            vm = ChoreViewModel(repository, pins, fakeCheckPassword)
        }
    }

    @After
    fun tearDown() {
        pins.clearPin()
    }

    // Waits (max 5s) until uiState matches the condition.
    private suspend fun awaitState(check: (ChoreUiState) -> Boolean) =
        withTimeout(5_000) { vm.uiState.first(check) }

    @Test
    fun tickingChoreUpdatesState() = runBlocking<Unit> {
        vm.addChore("  Brush teeth  ", 3)
        vm.addChore("", 5)          // ignored: blank title
        vm.addChore("Nothing", 0)   // ignored: zero points

        val chore = awaitState { it.chores.isNotEmpty() }.chores.single()
        assertEquals("Brush teeth", chore.title)

        vm.toggleChore(chore)
        val done = awaitState { it.balance == 3 && chore.id in it.completedTodayIds }
        assertEquals(setOf(chore.id), done.completedTodayIds)
    }

    @Test
    fun editingChoreAndRewardUpdatesState() = runBlocking<Unit> {
        vm.addChore("Make bed", 5)
        vm.addReward("Sticker", 5)
        val start = awaitState { it.chores.isNotEmpty() && it.rewards.isNotEmpty() }

        vm.updateChore(start.chores.single(), "  Make the bed ", 8)
        vm.updateReward(start.rewards.single(), "Big sticker", 7)
        vm.updateChore(start.chores.single(), "", 8) // ignored: blank title

        val after = awaitState { it.chores.single().points == 8 && it.rewards.single().cost == 7 }
        assertEquals("Make the bed", after.chores.single().title)
        assertEquals("Big sticker", after.rewards.single().title)
    }

    @Test
    fun redeemWithoutPointsShowsMessage() = runBlocking<Unit> {
        vm.redeemReward(Reward("r1", "Ice cream", 10))
        val msg = withTimeout(5_000) { vm.message.first { it != null } }
        assertEquals("Not enough points for Ice cream", msg)
    }

    @Test
    fun cloudErrorsAreShownAsMessages() = runBlocking<Unit> {
        repository.fakeErrors.emit("Couldn't save a change. Try again.")
        val msg = withTimeout(5_000) { vm.message.first { it != null } }
        assertEquals("Couldn't save a change. Try again.", msg)
    }

    // A change from "another device" reaches the screen through the ViewModel.
    @Test
    fun remoteChangesArePassedToTheScreen() = runBlocking<Unit> {
        val change = RemoteChange(RemoteChange.Kind.POINTS, RemoteChange.Type.ADDED, "Make bed", 5)
        // UNDISPATCHED: start listening right away, before the fake emits.
        val received = async(start = CoroutineStart.UNDISPATCHED) {
            withTimeout(5_000) { vm.remoteChanges.first() }
        }
        repository.fakeRemoteChanges.emit(listOf(change))
        assertEquals(listOf(change), received.await())
    }

    @Test
    fun ticksResetAfterMidnight() = runBlocking<Unit> {
        vm.addChore("Make bed", 5)
        val chore = awaitState { it.chores.isNotEmpty() }.chores.single()
        vm.toggleChore(chore)
        awaitState { chore.id in it.completedTodayIds }

        now = Date(now.time + 24L * 60 * 60 * 1000) // tomorrow
        vm.refreshDate()

        val next = awaitState { it.completedTodayIds.isEmpty() }
        assertEquals(5, next.balance) // points earned yesterday are kept
    }

    @Test
    fun parentStartsLockedAndPinUnlocksIt() = runBlocking<Unit> {
        val start = awaitState { true }
        assertFalse(start.hasPin)
        assertFalse(start.isParentUnlocked)

        vm.createPin("1234")
        awaitState { it.hasPin && it.isParentUnlocked }

        vm.lockParent()
        awaitState { !it.isParentUnlocked }

        assertFalse(vm.unlockParent("0000"))
        assertTrue(vm.unlockParent("1234"))
        awaitState { it.isParentUnlocked }
    }

    @Test
    fun changePinNeedsTheCurrentPin() {
        vm.createPin("1234")
        assertFalse(vm.changePin("9999", "5678")) // wrong current PIN
        assertTrue(vm.changePin("1234", "5678"))
        assertFalse(vm.unlockParent("1234"))
        assertTrue(vm.unlockParent("5678"))
    }

    @Test
    fun resetPinNeedsPasswordAndKeepsData() = runBlocking<Unit> {
        vm.createPin("1234")
        vm.addChore("Make bed", 5)
        vm.addReward("Sticker", 5)
        val chore = awaitState { it.chores.isNotEmpty() && it.rewards.isNotEmpty() }.chores.single()
        vm.toggleChore(chore)
        awaitState { it.balance == 5 }

        // Wrong password: error, PIN kept.
        var error: Int? = null
        vm.resetPin("guess") { error = it }
        assertEquals(R.string.reset_pin_error_wrong, error)
        assertTrue(pins.hasPin())

        // Right password: PIN cleared, but chores, rewards and points are all still there.
        vm.resetPin("secret") { error = it }
        assertNull(error)
        val after = awaitState { !it.hasPin }
        assertFalse(after.isParentUnlocked)
        assertFalse(pins.hasPin())
        assertEquals(1, after.chores.size)
        assertEquals(1, after.rewards.size)
        assertEquals(5, after.balance)
    }
}

package com.nicholasnixon.dailychore.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nicholasnixon.dailychore.data.model.Reward
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Date

/**
 * Checks the data rules (once per day, no overspending, deleting keeps points) using the
 * in-memory FakeChoreRepository. The Firestore version keeps the same rules the same way
 * (same "{choreId}_{date}" ids, same mutex); it's checked by hand in the Firebase console.
 */
@RunWith(AndroidJUnit4::class)
class ChoreRepositoryTest {

    private lateinit var repository: FakeChoreRepository

    // A fake clock the tests can move forward ("pretend it's tomorrow").
    private var now = Date()

    @Before
    fun setUp() {
        repository = FakeChoreRepository(clock = { now })
    }

    private suspend fun doneToday() = repository.completedIdsOn(repository.today()).first()

    // runBlocking lets a normal test call suspend functions.
    @Test
    fun completingChoreAddsPointsOncePerDay() = runBlocking {
        repository.addChore("Make bed", 5)
        val chore = repository.chores.first().single()

        repository.completeChore(chore)
        repository.completeChore(chore) // second tick on the same day is ignored

        assertEquals(5, repository.balance.first())
        assertEquals(setOf(chore.id), doneToday())

        repository.undoChore(chore)
        assertEquals(0, repository.balance.first())
    }

    @Test
    fun redeemOnlyWorksWithEnoughPoints() = runBlocking {
        repository.addChore("Feed dog", 10)
        repository.completeChore(repository.chores.first().single())

        assertFalse(repository.redeemReward(Reward("r1", "Movie night", 50)))
        assertEquals(10, repository.balance.first())

        assertTrue(repository.redeemReward(Reward("r2", "Sticker", 4)))
        assertEquals(6, repository.balance.first())
    }

    // Double-tap: completes at the same moment (on background threads) only count once.
    @Test
    fun doubleTapCompleteOnlyCountsOnce() = runBlocking {
        repository.addChore("Make bed", 5)
        val chore = repository.chores.first().single()

        List(5) { async(Dispatchers.Default) { repository.completeChore(chore) } }.awaitAll()

        assertEquals(5, repository.balance.first())
    }

    // Double-tap: two redeems at the same moment can't spend more points than the kid has.
    @Test
    fun doubleTapRedeemCannotOverspend() = runBlocking {
        repository.addChore("Make bed", 5)
        repository.completeChore(repository.chores.first().single())
        val sticker = Reward("r1", "Sticker", 5)

        val results = List(2) { async(Dispatchers.Default) { repository.redeemReward(sticker) } }.awaitAll()

        assertEquals(1, results.count { it }) // exactly one worked
        assertEquals(0, repository.balance.first())
    }

    @Test
    fun ticksResetOnANewDayButPointsStay() = runBlocking {
        repository.addChore("Make bed", 5)
        val chore = repository.chores.first().single()
        repository.completeChore(chore)

        now = Date(now.time + 24L * 60 * 60 * 1000) // tomorrow

        assertEquals(emptySet<String>(), doneToday())
        assertEquals(5, repository.balance.first())
    }

    @Test
    fun editingChangesTheItemButNotPointsEarned() = runBlocking {
        repository.addChore("Make bed", 5)
        repository.addReward("Sticker", 5)
        val chore = repository.chores.first().single()
        repository.completeChore(chore)

        repository.updateChore(chore.copy(title = "Make the bed", points = 8))
        repository.updateReward(repository.rewards.first().single().copy(cost = 3))

        assertEquals("Make the bed", repository.chores.first().single().title)
        assertEquals(3, repository.rewards.first().single().cost)
        assertEquals(5, repository.balance.first()) // earned before the edit
    }

    @Test
    fun deletingChoreKeepsItsPoints() = runBlocking {
        repository.addChore("Make bed", 5)
        val chore = repository.chores.first().single()
        repository.completeChore(chore)

        repository.deleteChore(chore)

        assertTrue(repository.chores.first().isEmpty())
        assertEquals(5, repository.balance.first())
    }

    @Test
    fun listsAreSortedLikeBefore() = runBlocking {
        repository.addChore("walk dog", 1)
        repository.addChore("Brush teeth", 1)
        repository.addReward("Movie", 50)
        repository.addReward("Sticker", 5)

        assertEquals(listOf("Brush teeth", "walk dog"), repository.chores.first().map { it.title })
        assertEquals(listOf("Sticker", "Movie"), repository.rewards.first().map { it.title })
    }
}

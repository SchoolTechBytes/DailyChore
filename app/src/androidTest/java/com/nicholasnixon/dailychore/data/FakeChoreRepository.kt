package com.nicholasnixon.dailychore.data

import com.nicholasnixon.dailychore.data.model.Chore
import com.nicholasnixon.dailychore.data.model.PointsEntry
import com.nicholasnixon.dailychore.data.model.RemoteChange
import com.nicholasnixon.dailychore.data.model.Reward
import com.nicholasnixon.dailychore.data.repository.ChoreRepository
import com.nicholasnixon.dailychore.data.repository.FirestoreChoreRepository
import com.nicholasnixon.dailychore.data.repository.formatDay
import com.nicholasnixon.dailychore.data.repository.sortedChores
import com.nicholasnixon.dailychore.data.repository.sortedRewards
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Date
import java.util.concurrent.atomic.AtomicInteger

/**
 * A ChoreRepository that keeps everything in memory, for tests: no Firebase, no internet,
 * and a fresh empty "database" for every test.
 *
 * It follows the same rules as FirestoreChoreRepository, in the same way:
 * - a completion is stored under "{choreId}_{date}", so completing twice writes the same key
 * - redeem checks the balance inside a mutex
 *
 * Each "table" is a MutableStateFlow holding a Map (id → item). update { } changes it in one
 * safe step even if several threads call at once, and every collector sees the new value,
 * just like a snapshot listener.
 *
 * @param clock gives the current time, so tests can pretend it's tomorrow.
 */
class FakeChoreRepository(private val clock: () -> Date = { Date() }) : ChoreRepository {

    private val choreMap = MutableStateFlow<Map<String, Chore>>(emptyMap())
    private val rewardMap = MutableStateFlow<Map<String, Reward>>(emptyMap())
    private val entryMap = MutableStateFlow<Map<String, PointsEntry>>(emptyMap())
    private val nextId = AtomicInteger(1)
    private val mutex = Mutex()

    /** Tests can emit here to pretend the cloud reported a problem. */
    val fakeErrors = MutableSharedFlow<String>(extraBufferCapacity = 8)
    override val errors: Flow<String> = fakeErrors

    /** Tests can emit here to pretend another device changed something. */
    val fakeRemoteChanges = MutableSharedFlow<List<RemoteChange>>(extraBufferCapacity = 8)
    override val remoteChanges: Flow<List<RemoteChange>> = fakeRemoteChanges

    override val chores: Flow<List<Chore>> = choreMap.map { it.values.toList().sortedChores() }
    override val rewards: Flow<List<Reward>> = rewardMap.map { it.values.toList().sortedRewards() }
    override val balance: Flow<Int> = entryMap.map { entries -> entries.values.sumOf { it.amount } }

    override fun completedIdsOn(date: String): Flow<Set<String>> =
        entryMap.map { entries -> entries.values.filter { it.date == date }.mapNotNull { it.choreId }.toSet() }

    private fun newId() = "id${nextId.getAndIncrement()}"

    override fun addChore(title: String, points: Int) {
        val id = newId()
        choreMap.update { it + (id to Chore(id, title, points)) }
    }

    override fun updateChore(chore: Chore) = choreMap.update { if (chore.id in it) it + (chore.id to chore) else it }

    override fun deleteChore(chore: Chore) = choreMap.update { it - chore.id }

    override fun addReward(title: String, cost: Int) {
        val id = newId()
        rewardMap.update { it + (id to Reward(id, title, cost)) }
    }

    override fun updateReward(reward: Reward) = rewardMap.update { if (reward.id in it) it + (reward.id to reward) else it }

    override fun deleteReward(reward: Reward) = rewardMap.update { it - reward.id }

    override fun completeChore(chore: Chore) {
        val date = today()
        val id = FirestoreChoreRepository.completionId(chore.id, date)
        entryMap.update { it + (id to PointsEntry(id, chore.id, chore.title, chore.points, date)) }
    }

    override fun undoChore(chore: Chore) =
        entryMap.update { it - FirestoreChoreRepository.completionId(chore.id, today()) }

    override suspend fun redeemReward(reward: Reward): Boolean = mutex.withLock {
        val current = entryMap.value.values.sumOf { it.amount }
        if (current < reward.cost) return@withLock false
        val id = newId()
        entryMap.update { it + (id to PointsEntry(id, null, "Redeemed: ${reward.title}", -reward.cost, today())) }
        true
    }

    override fun today(): String = formatDay(clock())
}

package com.nicholasnixon.dailychore.data.repository

import com.nicholasnixon.dailychore.data.model.Chore
import com.nicholasnixon.dailychore.data.model.RemoteChange
import com.nicholasnixon.dailychore.data.model.Reward
import kotlinx.coroutines.flow.Flow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Everything the app can do with chore/reward/points data, without saying HOW it's stored.
 * (An interface is a list of promises: any class that implements it must provide these.)
 *
 * - The app uses [FirestoreChoreRepository] (cloud database).
 * - Tests use FakeChoreRepository (keeps everything in memory, no internet needed).
 * The ViewModel only knows this interface, so it works with either one.
 *
 * Rules every implementation keeps:
 * - a chore gives its points at most once per day
 * - you can't redeem a reward you don't have enough points for
 * - deleting a chore keeps the points already earned
 */
interface ChoreRepository {

    // --- Live data the screens watch ---

    /** All chores, sorted by title (ignoring upper/lower case). */
    val chores: Flow<List<Chore>>

    /** All rewards, cheapest first, then by title. */
    val rewards: Flow<List<Reward>>

    /** Sum of all points entries. */
    val balance: Flow<Int>

    /** Ids of chores completed on [date] ("yyyy-MM-dd"). */
    fun completedIdsOn(date: String): Flow<Set<String>>

    /**
     * Messages about things that went wrong in the background (a save that failed, or
     * the cloud refusing to send data). The ViewModel shows them as a snackbar.
     */
    val errors: Flow<String>

    /**
     * Changes made by ANOTHER device or the Firebase console, while this Flow is collected.
     * Each emission is one batch (everything that arrived together). The data already on
     * screen when collecting starts, and this device's own changes, are not included.
     */
    val remoteChanges: Flow<List<RemoteChange>>

    // --- Parent: manage chores and rewards ---
    // These don't wait for the cloud: the change shows straight away and is sent when online.

    fun addChore(title: String, points: Int)
    fun updateChore(chore: Chore)
    fun deleteChore(chore: Chore)

    fun addReward(title: String, cost: Int)
    fun updateReward(reward: Reward)
    fun deleteReward(reward: Reward)

    // --- Kid: do chores and spend points ---

    /** Gives the chore's points for today. Doing it twice on the same day changes nothing. */
    fun completeChore(chore: Chore)

    /** Un-ticks today's completion and takes its points back. */
    fun undoChore(chore: Chore)

    /** Spends points. @return true if it worked, false if there weren't enough points. */
    suspend fun redeemReward(reward: Reward): Boolean

    /** Today's date as "yyyy-MM-dd". */
    fun today(): String
}

/**
 * Formats a date as "yyyy-MM-dd". Shared by both repositories.
 * (java.time.LocalDate needs Android 8 / API 26; our minSdk is 24, so we use SimpleDateFormat.)
 */
fun formatDay(date: Date): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(date)

/** Sort orders shared by both repositories (the same orders the app used in Module 2). */
fun List<Chore>.sortedChores(): List<Chore> = sortedBy { it.title.lowercase() }

fun List<Reward>.sortedRewards(): List<Reward> =
    sortedWith(compareBy<Reward> { it.cost }.thenBy { it.title.lowercase() })

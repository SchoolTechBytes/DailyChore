package com.nicholasnixon.dailychore.data.model

/*
 * The app's data, as plain Kotlin classes (no Room or Firebase annotations).
 * Ids are Strings because Firestore document IDs are text.
 * In Firestore each one is a document under users/{uid}/...:
 *   chores/{id}         title, points
 *   rewards/{id}        title, cost
 *   pointsEntries/{id}  choreId (or null), description, amount, date
 */

/** A chore the parent sets up, e.g. "Make bed" worth 5 points. */
data class Chore(
    val id: String,
    val title: String,
    val points: Int
)

/** A reward the kid can buy with points, e.g. "30 min screen time" costing 20 points. */
data class Reward(
    val id: String,
    val title: String,
    val cost: Int
)

/**
 * One line in the points history (like a bank statement).
 * - Finishing a chore: positive amount, choreId set. Its id is "{choreId}_{date}", so a chore
 *   can only be completed once per day (a second tap writes the same document again).
 * - Redeeming a reward: negative amount, choreId = null, automatic id.
 * The balance is the sum of all amounts. Deleting a chore keeps its entries (and the points).
 */
data class PointsEntry(
    val id: String,
    val choreId: String?,
    val description: String,
    val amount: Int,
    // "yyyy-MM-dd", e.g. "2026-12-04".
    val date: String
)

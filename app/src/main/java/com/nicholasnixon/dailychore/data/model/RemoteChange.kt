package com.nicholasnixon.dailychore.data.model

/**
 * One change to the cloud data that came from ANOTHER device or the Firebase console
 * (not from this phone). Used to show a snackbar such as "Make bed was completed".
 *
 * @param title the chore/reward title, or for points entries the chore title / reward name
 * @param amount points entries only: positive = chore completed, negative = reward redeemed
 */
data class RemoteChange(
    val kind: Kind,
    val type: Type,
    val title: String,
    val amount: Int = 0
) {
    /** Which collection changed. */
    enum class Kind { CHORE, REWARD, POINTS }

    /** What happened to the document (the same three types Firestore reports). */
    enum class Type { ADDED, MODIFIED, REMOVED }
}

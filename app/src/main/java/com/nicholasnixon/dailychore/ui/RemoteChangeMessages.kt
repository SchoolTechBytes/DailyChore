package com.nicholasnixon.dailychore.ui

import android.content.res.Resources
import androidx.annotation.StringRes
import com.nicholasnixon.dailychore.R
import com.nicholasnixon.dailychore.data.model.RemoteChange
import com.nicholasnixon.dailychore.data.model.RemoteChange.Kind
import com.nicholasnixon.dailychore.data.model.RemoteChange.Type

/** More changes than this arriving together get one summary snackbar instead of a list. */
const val MAX_LISTED_CHANGES = 3

/**
 * Which message to show for a change from another device. Each string has one %1$s for the
 * title, e.g. "⭐ %1$s was completed". Kept separate from the snackbar code so a plain unit
 * test can check it.
 */
@StringRes
fun RemoteChange.messageRes(): Int = when (kind) {
    Kind.POINTS -> when (type) {
        // amount > 0: a chore completion; amount < 0: a reward redemption.
        Type.ADDED -> if (amount >= 0) R.string.remote_chore_completed else R.string.remote_reward_redeemed
        Type.REMOVED -> if (amount >= 0) R.string.remote_chore_unticked else R.string.remote_redeem_removed
        Type.MODIFIED -> R.string.remote_points_changed
    }
    Kind.CHORE -> when (type) {
        Type.ADDED -> R.string.remote_chore_added
        Type.MODIFIED -> R.string.remote_chore_changed
        Type.REMOVED -> R.string.remote_chore_removed
    }
    Kind.REWARD -> when (type) {
        Type.ADDED -> R.string.remote_reward_added
        Type.MODIFIED -> R.string.remote_reward_changed
        Type.REMOVED -> R.string.remote_reward_removed
    }
}

/**
 * The snackbar text for one batch: one line per change, or "5 changes from another device"
 * when there are more than [MAX_LISTED_CHANGES] (e.g. after being offline).
 */
fun snackbarText(batch: List<RemoteChange>, resources: Resources): String =
    if (batch.size > MAX_LISTED_CHANGES) {
        resources.getQuantityString(R.plurals.remote_many_changes, batch.size, batch.size)
    } else {
        batch.joinToString("\n") { resources.getString(it.messageRes(), it.title) }
    }

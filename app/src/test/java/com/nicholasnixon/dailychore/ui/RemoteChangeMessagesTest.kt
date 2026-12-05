package com.nicholasnixon.dailychore.ui

import com.nicholasnixon.dailychore.R
import com.nicholasnixon.dailychore.data.model.RemoteChange
import com.nicholasnixon.dailychore.data.model.RemoteChange.Kind
import com.nicholasnixon.dailychore.data.model.RemoteChange.Type
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Plain JVM test (no emulator): checks which snackbar message each kind of change gets.
 * Only the string resource ids are compared, so no Android Resources object is needed.
 */
class RemoteChangeMessagesTest {

    private fun res(kind: Kind, type: Type, amount: Int = 0) =
        RemoteChange(kind, type, "Make bed", amount).messageRes()

    @Test
    fun pointsEntries() {
        assertEquals(R.string.remote_chore_completed, res(Kind.POINTS, Type.ADDED, amount = 5))
        assertEquals(R.string.remote_chore_unticked, res(Kind.POINTS, Type.REMOVED, amount = 5))
        assertEquals(R.string.remote_reward_redeemed, res(Kind.POINTS, Type.ADDED, amount = -5))
        assertEquals(R.string.remote_redeem_removed, res(Kind.POINTS, Type.REMOVED, amount = -5))
        assertEquals(R.string.remote_points_changed, res(Kind.POINTS, Type.MODIFIED, amount = 5))
    }

    @Test
    fun chores() {
        assertEquals(R.string.remote_chore_added, res(Kind.CHORE, Type.ADDED))
        assertEquals(R.string.remote_chore_changed, res(Kind.CHORE, Type.MODIFIED))
        assertEquals(R.string.remote_chore_removed, res(Kind.CHORE, Type.REMOVED))
    }

    @Test
    fun rewards() {
        assertEquals(R.string.remote_reward_added, res(Kind.REWARD, Type.ADDED))
        assertEquals(R.string.remote_reward_changed, res(Kind.REWARD, Type.MODIFIED))
        assertEquals(R.string.remote_reward_removed, res(Kind.REWARD, Type.REMOVED))
    }
}

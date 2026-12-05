package com.nicholasnixon.dailychore.data.repository

import android.util.Log
import com.google.android.gms.tasks.Task
import com.google.firebase.Firebase
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.firestore
import com.nicholasnixon.dailychore.data.model.Chore
import com.nicholasnixon.dailychore.data.model.PointsEntry
import com.nicholasnixon.dailychore.data.model.RemoteChange
import com.nicholasnixon.dailychore.data.model.Reward
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Date

/**
 * Stores everything in Cloud Firestore, under the signed-in parent:
 *   users/{uid}/chores, users/{uid}/rewards, users/{uid}/pointsEntries
 *
 * Reading: each Flow is a Firestore "snapshot listener". Firestore calls it once with the
 * current data, then again every time the data changes (from this phone, another phone, or
 * the console). When the user signs out, or nothing collects the Flow any more, the listener
 * is removed.
 *
 * Writing: Firestore saves the change on the phone first (so the screen updates at once,
 * even offline) and sends it to the cloud in the background. We never wait for the cloud;
 * if it later refuses a change, addOnFailureListener reports it through [errors].
 */
@OptIn(ExperimentalCoroutinesApi::class) // for flatMapLatest
class FirestoreChoreRepository(
    private val authRepository: AuthRepository,
    private val db: FirebaseFirestore = Firebase.firestore,
    private val clock: () -> Date = { Date() }
) : ChoreRepository {

    /** Lets only one redeem run at a time, so a double-tap can't spend the same points twice. */
    private val mutex = Mutex()

    // A SharedFlow passes each message on to whoever is collecting (the ViewModel).
    // extraBufferCapacity lets tryEmit() succeed from Firebase's callbacks without waiting.
    private val _errors = MutableSharedFlow<String>(extraBufferCapacity = 8)
    override val errors: Flow<String> = _errors.asSharedFlow()

    // --- Reading ---

    override val chores: Flow<List<Chore>> =
        listen({ it.collection(CHORES) }) { it.toChore() }.map { it.sortedChores() }

    override val rewards: Flow<List<Reward>> =
        listen({ it.collection(REWARDS) }) { it.toReward() }.map { it.sortedRewards() }

    override val balance: Flow<Int> =
        listen({ it.collection(POINTS) }) { it.toPointsEntry() }.map { entries -> entries.sumOf { it.amount } }

    /** A Firestore query: only the entries whose date field equals [date]. */
    override fun completedIdsOn(date: String): Flow<Set<String>> =
        listen({ it.collection(POINTS).whereEqualTo(FIELD_DATE, date) }) { it.toPointsEntry() }
            .map { entries -> entries.mapNotNull { it.choreId }.toSet() }

    /**
     * Watches [query] for whoever is signed in, turning each document into a T with [convert].
     * flatMapLatest: when the user changes (sign-out/sign-in), stop the old listener and
     * start a new one for the new user. Signed out = an empty list.
     */
    private fun <T> listen(query: (DocumentReference) -> Query, convert: (DocumentSnapshot) -> T?): Flow<List<T>> =
        authRepository.signedInUser
            .map { it?.uid }
            .distinctUntilChanged()
            .flatMapLatest { uid ->
                if (uid == null) flowOf(emptyList())
                else snapshots(query(userDoc(uid))).map { snapshot -> snapshot.documents.mapNotNull(convert) }
            }

    // --- Change notifications (changes from other devices / the console) ---

    /**
     * Listens to all three collections for the signed-in user and merges them into one Flow.
     * Stops (and removes the listeners) on sign-out or when nothing collects it.
     */
    override val remoteChanges: Flow<List<RemoteChange>> =
        authRepository.signedInUser
            .map { it?.uid }
            .distinctUntilChanged()
            .flatMapLatest { uid ->
                if (uid == null) emptyFlow()
                else merge(
                    changesIn(userDoc(uid).collection(CHORES), RemoteChange.Kind.CHORE),
                    changesIn(userDoc(uid).collection(REWARDS), RemoteChange.Kind.REWARD),
                    changesIn(userDoc(uid).collection(POINTS), RemoteChange.Kind.POINTS)
                )
            }
            .filter { it.isNotEmpty() }

    /**
     * Reports the changes in one collection, using snapshot.documentChanges (each change has a
     * type: ADDED, MODIFIED or REMOVED). Every change is written to Logcat (tag DailyChoreSync).
     *
     * Two kinds of change are skipped (logged, but not sent on):
     * - The initial load. The first snapshot lists every existing document as ADDED. It may come
     *   from the phone's cache and be followed by a "catch-up" from the server, so we treat
     *   everything up to and including the first snapshot that is NOT from the cache as the
     *   initial load. MetadataChanges.INCLUDE makes Firestore tell us when that switch happens,
     *   even if no data changed.
     * - This device's own writes. Firestore marks them with hasPendingWrites (not yet confirmed
     *   by the server). For a REMOVED document we check the whole snapshot, because the deleted
     *   document's own flag isn't kept.
     * documentChanges leaves out changes that only affect this metadata, so the server
     * confirming one of our writes later doesn't show up as a change.
     */
    private fun changesIn(collection: CollectionReference, kind: RemoteChange.Kind): Flow<List<RemoteChange>> = flow {
        var initialLoad = true
        snapshots(collection, MetadataChanges.INCLUDE).collect { snapshot ->
            val changes = snapshot.documentChanges.mapNotNull { change ->
                val type = when (change.type) {
                    DocumentChange.Type.ADDED -> RemoteChange.Type.ADDED
                    DocumentChange.Type.MODIFIED -> RemoteChange.Type.MODIFIED
                    DocumentChange.Type.REMOVED -> RemoteChange.Type.REMOVED
                }
                val fromThisDevice = if (type == RemoteChange.Type.REMOVED) {
                    snapshot.metadata.hasPendingWrites()
                } else {
                    change.document.metadata.hasPendingWrites()
                }
                val remoteChange = change.document.toRemoteChange(kind, type)
                val outcome = when {
                    initialLoad -> "initial load, skipped"
                    fromThisDevice -> "this device, skipped"
                    else -> "remote"
                }
                Log.d(SYNC_TAG, "${collection.id} $type \"${remoteChange?.title}\" ($outcome)")
                remoteChange.takeIf { !initialLoad && !fromThisDevice }
            }
            if (!snapshot.metadata.isFromCache) initialLoad = false
            emit(changes)
        }
    }

    private fun DocumentSnapshot.toRemoteChange(kind: RemoteChange.Kind, type: RemoteChange.Type): RemoteChange? =
        when (kind) {
            RemoteChange.Kind.CHORE -> toChore()?.let { RemoteChange(kind, type, it.title, it.points) }
            RemoteChange.Kind.REWARD -> toReward()?.let { RemoteChange(kind, type, it.title, it.cost) }
            RemoteChange.Kind.POINTS -> toPointsEntry()?.let {
                RemoteChange(kind, type, it.description.removePrefix(REDEEMED_PREFIX), it.amount)
            }
        }

    /**
     * Turns a snapshot listener into a Flow (the same callbackFlow pattern as AuthRepository).
     * awaitClose removes the listener when the Flow stops being collected.
     * [metadataChanges] INCLUDE also calls us when only the metadata changes (see changesIn).
     */
    private fun snapshots(
        query: Query,
        metadataChanges: MetadataChanges = MetadataChanges.EXCLUDE
    ): Flow<QuerySnapshot> = callbackFlow {
        val registration = query.addSnapshotListener(metadataChanges) { snapshot, error ->
            if (error != null) {
                // e.g. PERMISSION_DENIED if the rules don't allow this user. Firestore stops this
                // listener after an error; we report it instead of crashing the app.
                Log.w(TAG, "Listener failed", error)
                _errors.tryEmit(messageFor(error, loading = true))
                return@addSnapshotListener
            }
            if (snapshot != null) trySend(snapshot)
        }
        awaitClose { registration.remove() }
    }

    // --- Parent: manage chores and rewards ---

    // document() with no id = Firestore makes up a new unique id.
    override fun addChore(title: String, points: Int) =
        write { it.collection(CHORES).document().set(mapOf(FIELD_TITLE to title, FIELD_POINTS to points)) }

    // update() changes only these fields; the document keeps its id.
    override fun updateChore(chore: Chore) =
        write { it.collection(CHORES).document(chore.id).update(FIELD_TITLE, chore.title, FIELD_POINTS, chore.points) }

    // Only the chore is deleted: its pointsEntries stay, so the points earned are kept.
    override fun deleteChore(chore: Chore) =
        write { it.collection(CHORES).document(chore.id).delete() }

    override fun addReward(title: String, cost: Int) =
        write { it.collection(REWARDS).document().set(mapOf(FIELD_TITLE to title, FIELD_COST to cost)) }

    override fun updateReward(reward: Reward) =
        write { it.collection(REWARDS).document(reward.id).update(FIELD_TITLE, reward.title, FIELD_COST, reward.cost) }

    override fun deleteReward(reward: Reward) =
        write { it.collection(REWARDS).document(reward.id).delete() }

    // --- Kid: do chores and spend points ---

    /**
     * The document id is "{choreId}_{date}". Ticking twice (or on two phones) writes the SAME
     * document again instead of adding a second one, so the points can't be counted twice.
     */
    override fun completeChore(chore: Chore) {
        val date = today()
        write {
            it.collection(POINTS).document(completionId(chore.id, date))
                .set(entryFields(chore.id, chore.title, chore.points, date))
        }
    }

    override fun undoChore(chore: Chore) =
        write { it.collection(POINTS).document(completionId(chore.id, today())).delete() }

    /**
     * Checks the balance, then adds a negative entry with an automatic id.
     * balance.first() reads what Firestore has on this phone, including changes not yet sent
     * to the cloud, so a quick second tap sees the first one. The timeout stops us waiting
     * forever (holding the mutex) if the listener fails.
     *
     * KNOWN LIMIT: two phones redeeming at the same moment can both see enough points and
     * overspend. Fixing that needs a Firestore transaction, which only works online.
     */
    override suspend fun redeemReward(reward: Reward): Boolean = mutex.withLock {
        val current = withTimeoutOrNull(BALANCE_TIMEOUT_MS) { balance.first() }
        if (current == null) {
            _errors.tryEmit("Couldn't check your points. Try again.")
            return@withLock false
        }
        if (current < reward.cost) return@withLock false
        write {
            it.collection(POINTS).document()
                .set(entryFields(null, REDEEMED_PREFIX + reward.title, -reward.cost, today()))
        }
        true
    }

    override fun today(): String = formatDay(clock())

    // --- Helpers ---

    private fun userDoc(uid: String): DocumentReference = db.collection(USERS).document(uid)

    /**
     * Runs a write for the signed-in user without waiting for the cloud.
     * Firestore keeps the write and sends it when online; it only fails if the cloud refuses it.
     */
    private fun write(block: (DocumentReference) -> Task<Void>) {
        val uid = authRepository.currentUser?.uid ?: return
        block(userDoc(uid)).addOnFailureListener { error ->
            Log.w(TAG, "Write failed", error)
            _errors.tryEmit(messageFor(error, loading = false))
        }
    }

    private fun messageFor(error: Exception, loading: Boolean): String =
        if ((error as? FirebaseFirestoreException)?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
            "The cloud database refused access. Check the Firestore rules."
        } else if (loading) {
            "Couldn't load your data. Try again later."
        } else {
            "Couldn't save a change. Try again."
        }

    private fun entryFields(choreId: String?, description: String, amount: Int, date: String) = mapOf(
        FIELD_CHORE_ID to choreId,
        FIELD_DESCRIPTION to description,
        FIELD_AMOUNT to amount,
        FIELD_DATE to date
    )

    // We read each field by hand instead of using toObject(): it doesn't break when the release
    // build's optimizer (R8) renames classes, and a document typed by hand in the console with a
    // missing or wrong field is skipped (null) instead of crashing the app.
    // Firestore stores whole numbers as Long, so `as? Number` then toInt().

    private fun DocumentSnapshot.toChore(): Chore? {
        val title = getString(FIELD_TITLE) ?: return null
        val points = (get(FIELD_POINTS) as? Number)?.toInt() ?: return null
        return Chore(id, title, points)
    }

    private fun DocumentSnapshot.toReward(): Reward? {
        val title = getString(FIELD_TITLE) ?: return null
        val cost = (get(FIELD_COST) as? Number)?.toInt() ?: return null
        return Reward(id, title, cost)
    }

    private fun DocumentSnapshot.toPointsEntry(): PointsEntry? {
        val amount = (get(FIELD_AMOUNT) as? Number)?.toInt() ?: return null
        val date = getString(FIELD_DATE) ?: return null
        return PointsEntry(id, get(FIELD_CHORE_ID) as? String, getString(FIELD_DESCRIPTION).orEmpty(), amount, date)
    }

    companion object {
        private const val TAG = "FirestoreRepo"
        // Filter Logcat by this tag to see every ADDED / MODIFIED / REMOVED change.
        private const val SYNC_TAG = "DailyChoreSync"
        const val REDEEMED_PREFIX = "Redeemed: "
        private const val BALANCE_TIMEOUT_MS = 5_000L

        // Collection and field names, written once so a typo can't creep in.
        private const val USERS = "users"
        private const val CHORES = "chores"
        private const val REWARDS = "rewards"
        private const val POINTS = "pointsEntries"
        private const val FIELD_TITLE = "title"
        private const val FIELD_POINTS = "points"
        private const val FIELD_COST = "cost"
        private const val FIELD_CHORE_ID = "choreId"
        private const val FIELD_DESCRIPTION = "description"
        private const val FIELD_AMOUNT = "amount"
        private const val FIELD_DATE = "date"

        /** Id of the "chore done on this day" entry, e.g. "aB3xY_2026-12-04". */
        fun completionId(choreId: String, date: String) = "${choreId}_$date"
    }
}

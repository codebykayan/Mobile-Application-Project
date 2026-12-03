package com.example.tinysteps_1.data.repository

import com.example.tinysteps_1.data.model.Child
import com.example.tinysteps_1.data.model.Reward
import com.example.tinysteps_1.data.model.RewardRequest
import com.example.tinysteps_1.data.model.StarBalance
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.firestore
import com.google.firebase.firestore.snapshots
import com.google.firebase.firestore.toObject
import com.google.firebase.firestore.toObjects
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

/** Parent approves/rejects. Child requests require a securely paired anonymous session. */
class RewardRequestRepository {
    private val db = Firebase.firestore
    private val requests = db.collection("rewardRequests")
    private val rewards = db.collection("rewards")
    private val balances = db.collection("starBalances")

    fun observeParentRequests(parentId: String): Flow<List<RewardRequest>> {
        require(parentId.isNotBlank())
        return requests.whereEqualTo("parentId", parentId)
            .snapshots().map { it.toObjects<RewardRequest>() }
    }

    fun observeChildRequests(childId: String): Flow<List<RewardRequest>> {
        require(childId.isNotBlank())
        return requests.whereEqualTo("childId", childId)
            .snapshots().map { it.toObjects<RewardRequest>() }
    }

    /**
     * Calling this before secure pairing rules are installed must fail closed.
     * Firestore rules must verify that auth.uid is the device linked to childId,
     * and prevent forging parentId, cost, and reward details.
     */
    suspend fun requestReward(childId: String, rewardId: String): String {
        val user = Firebase.auth.currentUser ?: error("Child device must sign in")
        check(user.isAnonymous) { "Use the paired child session" }
        require(childId.isNotBlank() && rewardId.isNotBlank())
        val reward = rewards.document(rewardId).get().await()
            .toObject(Reward::class.java) ?: error("Reward not found")
        check(!reward.archived && childId in reward.childIds) { "Reward unavailable" }
        val balance = balances.document(childId).get().await()
            .toObject(StarBalance::class.java) ?: error("Star balance unavailable")
        check(balance.availableStars >= reward.starsRequired) { "Not enough stars" }
        val pending = requests.whereEqualTo("childId", childId)
            .whereEqualTo("rewardId", rewardId)
            .whereEqualTo("status", "PENDING").get().await()
        check(pending.isEmpty) { "A request is already pending" }
        val ref = requests.document()
        ref.set(RewardRequest(
            requestId = ref.id,
            parentId = reward.parentId,
            childId = childId,
            rewardId = rewardId,
            rewardName = reward.name,
            rewardImage = reward.image,
            starsRequired = reward.starsRequired,
            status = "PENDING",
            requestedAt = Timestamp.now()
        )).await()
        return ref.id
    }

    /**
     * Atomic approval and deduction. Firestore rules still need to enforce
     * the entire state transition / corresponding balance change.
     */
    suspend fun respondToRequest(requestId: String, approve: Boolean, message: String = "") {
        val user = Firebase.auth.currentUser ?: error("Parent must sign in")
        check(!user.isAnonymous) { "Only a parent may respond" }
        require(requestId.isNotBlank())
        val requestRef = requests.document(requestId)
        db.runTransaction { tx ->
            val request = tx.get(requestRef).toObject(RewardRequest::class.java)
                ?: error("Request not found")
            check(request.parentId == user.uid && request.status == "PENDING") {
                "Not allowed or request already handled"
            }
            val childRef = db.collection("children").document(request.childId)
            val balanceRef = balances.document(request.childId)
            // All transaction reads must precede writes.
            val child = tx.get(childRef).toObject(Child::class.java)
                ?: error("Child not found")
            val balance = tx.get(balanceRef).toObject(StarBalance::class.java)
                ?: error("Star balance not initialized")
            check(child.parentId == user.uid && balance.parentId == user.uid) {
                "Child does not belong to parent"
            }
            if (approve) {
                check(balance.availableStars >= request.starsRequired) {
                    "Not enough stars"
                }
                tx.update(balanceRef, mapOf(
                    "availableStars" to balance.availableStars - request.starsRequired,
                    "spentStars" to balance.spentStars + request.starsRequired
                ))
            }
            tx.update(requestRef, mapOf(
                "status" to if (approve) "APPROVED" else "REJECTED",
                "parentMessage" to message,
                "respondedAt" to Timestamp.now()
            ))
        }.await()
    }

    suspend fun approveRequest(requestId: String, message: String = "") =
        respondToRequest(requestId, approve = true, message = message)

    suspend fun rejectRequest(requestId: String, message: String = "") =
        respondToRequest(requestId, approve = false, message = message)
}

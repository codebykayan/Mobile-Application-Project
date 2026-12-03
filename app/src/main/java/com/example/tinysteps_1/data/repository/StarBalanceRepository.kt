package com.example.tinysteps_1.data.repository

import com.example.tinysteps_1.data.model.Child
import com.example.tinysteps_1.data.model.StarBalance
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.firestore
import com.google.firebase.firestore.snapshots
import com.google.firebase.firestore.toObject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

/** Star balances are not client-authoritative until rules enforce earning criteria. */
class StarBalanceRepository {
    private val db = Firebase.firestore
    private val balances = db.collection("starBalances")

    fun observeBalance(childId: String): Flow<StarBalance> {
        require(childId.isNotBlank())
        return balances.document(childId).snapshots().map { snapshot ->
            snapshot.toObject<StarBalance>() ?: StarBalance(childId = childId)
        }
    }

    suspend fun getBalance(childId: String): StarBalance? {
        require(childId.isNotBlank())
        return balances.document(childId).get().await().toObject(StarBalance::class.java)
    }

    /** Parent-only initialization; do not grant children balance-write permissions. */
    suspend fun ensureBalance(childId: String) {
        val user = Firebase.auth.currentUser ?: error("Parent must sign in")
        check(!user.isAnonymous)
        val child = db.collection("children").document(childId).get().await()
            .toObject(Child::class.java) ?: error("Child not found")
        check(child.parentId == user.uid && !child.isArchived) { "Access denied" }
        val ref = balances.document(childId)
        db.runTransaction { tx ->
            if (!tx.get(ref).exists()) {
                tx.set(ref, StarBalance(childId = childId, parentId = user.uid))
            }
        }.await()
    }
}

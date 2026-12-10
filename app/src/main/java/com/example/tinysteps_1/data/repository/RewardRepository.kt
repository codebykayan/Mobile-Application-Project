package com.example.tinysteps_1.data.repository

import com.example.tinysteps_1.data.model.Reward
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.firestore
import com.google.firebase.firestore.snapshots
import com.google.firebase.firestore.toObjects
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.tasks.await


class RewardRepository {
    private val db = Firebase.firestore
    private val rewards = db.collection("rewards")

    private fun parentUid(): String {
        val user = Firebase.auth.currentUser ?: error("Sign in as a parent first")
        check(!user.isAnonymous) { "Only a parent can manage rewards" }
        return user.uid
    }

    private suspend fun validateChildren(parentId: String, childIds: List<String>) {
        require(childIds.isNotEmpty()) { "Select at least one child" }
        for (childId in childIds.distinct()) {
            require(childId.isNotBlank())
            val child = db.collection("children").document(childId).get().await()
            check(child.exists() && child.getString("parentId") == parentId &&
                    child.getBoolean("archived") != true && child.getBoolean("isArchived") != true) {
                "Reward child does not belong to this parent or is archived"
            }
        }
    }

    fun observeParentRewards(): Flow<List<Reward>> {
        val uid = parentUid()
        return rewards.whereEqualTo("parentId", uid).snapshots().map { snapshot ->
            snapshot.toObjects<Reward>().filterNot { it.archived }
        }
    }


    fun observeChildRewards(childId: String): Flow<List<Reward>> {
        require(childId.isNotBlank())
        return flow {
            val child = ChildRepository().getLinkedChild() ?: error("Linked child not found")
            check(child.childId == childId && child.parentId.isNotBlank()) { "Invalid linked child" }
            emitAll(rewards.whereEqualTo("parentId", child.parentId)
                .whereArrayContains("childIds", childId).snapshots().map { snapshot ->
                    snapshot.toObjects<Reward>().filterNot { it.archived }
                })
        }
    }

    suspend fun getReward(rewardId: String): Reward? {
        require(rewardId.isNotBlank())
        return rewards.document(rewardId).get().await().toObject(Reward::class.java)
    }

    suspend fun createReward(
        name: String,
        image: String,
        starsRequired: Int,
        childIds: List<String>
    ): String {
        val uid = parentUid()
        require(name.isNotBlank()) { "Reward name is required" }
        require(starsRequired > 0) { "Stars required must be positive" }
        validateChildren(uid, childIds)
        val ref = rewards.document()
        ref.set(
            Reward(
                rewardId = ref.id,
                parentId = uid,
                name = name.trim(),
                image = image,
                starsRequired = starsRequired,
                childIds = childIds.distinct(),
                archived = false,
                createdAt = Timestamp.now()
            )
        ).await()
        return ref.id
    }

    suspend fun updateReward(
        rewardId: String,
        name: String,
        image: String,
        starsRequired: Int,
        childIds: List<String>
    ) {
        val uid = parentUid()
        require(name.isNotBlank() && starsRequired > 0)
        validateChildren(uid, childIds)
        val reward = getReward(rewardId) ?: error("Reward not found")
        check(reward.parentId == uid && !reward.archived) { "Access denied" }
        rewards.document(rewardId).update(
            mapOf(
                "name" to name.trim(),
                "image" to image,
                "starsRequired" to starsRequired,
                "childIds" to childIds.distinct()
            )
        ).await()
    }

    suspend fun archiveReward(rewardId: String) {
        val uid = parentUid()
        val reward = getReward(rewardId) ?: error("Reward not found")
        check(reward.parentId == uid) { "Access denied" }
        rewards.document(rewardId).update("archived", true).await()
    }
}

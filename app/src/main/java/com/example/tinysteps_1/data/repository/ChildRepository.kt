
package com.example.tinysteps_1.data.repository

import com.example.tinysteps_1.data.model.Child
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.firestore
import com.google.firebase.firestore.snapshots
import com.google.firebase.firestore.toObjects
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class ChildRepository {

    private val children = Firebase.firestore.collection("children")

    // Get the currently signed-in parent

    private fun currentParentId(): String {
        val user = Firebase.auth.currentUser
            ?: throw IllegalStateException("Parent is not signed in")

        check(!user.isAnonymous) {
            "Child accounts cannot manage children"
        }

        return user.uid
    }


    fun getChildren(parentId: String): Flow<List<Child>> {
        require(parentId == currentParentId()) {
            "Access denied: parent ID does not match"
        }

        return children
            .whereEqualTo("parentId", parentId)
            .snapshots()
            .map { snapshot ->
                snapshot.documents
                    .filter { document ->
                        document.getBoolean("archived") != true &&
                                document.getBoolean("isArchived") != true
                    }
                    .mapNotNull { document ->
                        document.toObject(Child::class.java)
                    }
            }
    }


    suspend fun getChild(childId: String): Child? {
        val child = children.document(childId)
            .get()
            .await()
            .toObject(Child::class.java)

        if (child != null) {
            check(child.parentId == currentParentId()) {
                "Access denied: child belongs to another parent"
            }
        }

        return child
    }

    suspend fun add(child: Child) {
        require(child.name.isNotBlank())
        require(child.age > 0)

        val parentId = currentParentId()
        val document = children.document()

        document.set(
            child.copy(
                childId = document.id,
                parentId = parentId,
                isArchived = false
            )
        ).await()
    }

    // Update child information

    suspend fun update(child: Child) {
        require(child.childId.isNotBlank())
        require(child.name.isNotBlank())
        require(child.age > 0)

        getChild(child.childId)
            ?: throw IllegalStateException("Child not found")

        children.document(child.childId)
            .update(
                mapOf(
                    "name" to child.name,
                    "age" to child.age,
                    "avatarColor" to child.avatarColor,
                    "favoriteColor" to child.favoriteColor
                )
            )
            .await()
    }


    suspend fun updateFavoriteColor(
        childId: String,
        color: Long
    ) {
        getChild(childId)
            ?: throw IllegalStateException("Child not found")

        children.document(childId)
            .update("favoriteColor", color)
            .await()
    }

    suspend fun archiveChild(childId: String) {
        require(childId.isNotBlank()) {
            "Child ID is required"
        }

        val parentId = currentParentId()

        val childRef = children.document(childId)
        val child = childRef.get().await()
            .toObject(Child::class.java)
            ?: throw IllegalArgumentException("Child not found")

        require(child.parentId == parentId) {
            "You cannot archive another parent's child"
        }
        childRef.update("archived", true).await()
    }
    suspend fun getLinkedChild(): Child? {
        val user = Firebase.auth.currentUser
            ?: error("Sign in first")

        check(user.isAnonymous) {
            "Child account required"
        }

        val request = PairingRequestRepository()
            .getRequest(user.uid)
            ?: error("Pairing request not found")

        check(
            request.status == "approved" &&
                    request.deviceUid == user.uid &&
                    request.childId.isNotBlank()
        ) {
            "Device is not linked"
        }

        return children.document(request.childId)
            .get()
            .await()
            .toObject(Child::class.java)
    }
    suspend fun updateBuddy(buddyId: String) {
        require(buddyId.matches(Regex("b[1-9]"))) {
            "Invalid buddy"
        }

        val child = getLinkedChild()
            ?: error("Child not found")

        children.document(child.childId)
            .update("buddyId", buddyId)
            .await()
    }
    suspend fun updateLinkedChildColor(color: Long) {
        val child = getLinkedChild()
            ?: error("Child not found")

        children.document(child.childId)
            .update("favoriteColor", color)
            .await()
    }
}

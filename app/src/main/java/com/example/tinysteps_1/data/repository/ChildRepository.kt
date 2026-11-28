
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
        return Firebase.auth.currentUser?.uid
            ?: throw IllegalStateException("Parent is not signed in")
    }

    // Get all children belonging to the signed-in parent
    fun getChildren(parentId: String): Flow<List<Child>> {
        require(parentId == currentParentId()) {
            "Access denied: parent ID does not match"
        }

        return children
            .whereEqualTo("parentId", parentId)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects<Child>()
            }
    }

    // Get one child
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

    // Add a new child
    suspend fun add(child: Child) {
        require(child.name.isNotBlank())
        require(child.age > 0)

        val parentId = currentParentId()
        val document = children.document()

        document.set(
            child.copy(
                childId = document.id,
                parentId = parentId
            )
        ).await()
    }

    // Update child information
    suspend fun update(child: Child) {
        require(child.childId.isNotBlank())
        require(child.name.isNotBlank())
        require(child.age > 0)

        val existingChild = getChild(child.childId)
            ?: throw IllegalStateException("Child not found")

        children.document(child.childId)
            .set(
                child.copy(parentId = existingChild.parentId)
            )
            .await()
    }

    // Update the child's favorite color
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
}

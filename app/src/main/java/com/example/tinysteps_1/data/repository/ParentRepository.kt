
package com.example.tinysteps_1.data.repository

import com.example.tinysteps_1.data.model.Parent
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore
import com.google.firebase.firestore.snapshots
import com.google.firebase.firestore.toObject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class ParentRepository {

    private val parents = Firebase.firestore.collection("parents")

    // Observe parent data in real time
    fun getParent(uid: String): Flow<Parent?> {
        return parents.document(uid)
            .snapshots()
            .map { snapshot -> snapshot.toObject<Parent>() }
    }

    // Create a parent profile after registration
    suspend fun createParent(parent: Parent) {
        require(parent.parentId.isNotBlank())
        parents.document(parent.parentId)
            .set(parent)
            .await()
    }

    // Update the app language
    suspend fun updateLanguage(uid: String, language: String) {
        require(language == "en" || language == "ar")
        val db = Firebase.firestore
        val children = db.collection("children")
            .whereEqualTo("parentId", uid).get().await()
        require(children.size() <= 499) { "Too many children for one language update" }
        val batch = db.batch()
        batch.update(parents.document(uid), "language", language)
        children.documents.forEach { child ->
            batch.update(child.reference, "language", language)
        }
        batch.commit().await()
    }

    // Update the parent's display name
    suspend fun updateParent(
        uid: String,
        name: String
    ) {
        require(uid.isNotBlank()) {
            "Parent ID is required"
        }

        val updatedName = name.trim()

        require(updatedName.isNotBlank()) {
            "Parent name cannot be empty"
        }

        parents.document(uid)
            .update("name", updatedName)
            .await()
    }
    suspend fun updateNotifications(
        uid: String,
        enabled: Boolean
    ) {
        require(uid.isNotBlank()) {
            "Parent ID is required"
        }

        parents.document(uid)
            .update("notificationsEnabled", enabled)
            .await()
    }
}

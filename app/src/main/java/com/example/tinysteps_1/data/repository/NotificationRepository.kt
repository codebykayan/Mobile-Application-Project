package com.example.tinysteps_1.data.repository

import com.example.tinysteps_1.data.model.AppNotification
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.firestore
import com.google.firebase.firestore.snapshots
import com.google.firebase.firestore.toObjects
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

/** Firestore inbox data; not Android push/FCM delivery. */
class NotificationRepository {
    private val notifications = Firebase.firestore.collection("notifications")

    private fun currentUid(): String = Firebase.auth.currentUser?.uid
        ?: error("Sign in first")

    fun observeMyNotifications(): Flow<List<AppNotification>> {
        val uid = currentUid()
        return notifications.whereEqualTo("recipientUid", uid).snapshots().map { snapshot ->
            snapshot.toObjects<AppNotification>()
                .sortedByDescending { it.createdAt?.seconds ?: 0L }
        }
    }

    suspend fun markRead(notificationId: String) {
        val uid = currentUid()
        require(notificationId.isNotBlank())
        val ref = notifications.document(notificationId)
        val entry = ref.get().await().toObject(AppNotification::class.java)
            ?: error("Notification not found")
        check(entry.recipientUid == uid) { "Access denied" }
        ref.update("read", true).await()
    }

    suspend fun markAllRead() {
        val uid = currentUid()
        val unread = notifications.whereEqualTo("recipientUid", uid)
            .whereEqualTo("read", false).get().await()
        // Firestore batches have a finite write limit; keep each batch small.
        unread.documents.chunked(400).forEach { group ->
            val batch = Firebase.firestore.batch()
            group.forEach { batch.update(it.reference, "read", true) }
            batch.commit().await()
        }
    }

    /**
     * This is intended for authorized server/workflow use only.
     * Do NOT grant general notification creation to arbitrary clients.
     */
    suspend fun createNotification(
        recipientUid: String,
        type: String,
        title: String,
        description: String,
        relatedId: String = ""
    ): String {
        require(recipientUid.isNotBlank() && type.isNotBlank() && title.isNotBlank())
        val ref = notifications.document()
        ref.set(AppNotification(
            notificationId = ref.id,
            recipientUid = recipientUid,
            type = type,
            title = title,
            description = description,
            relatedId = relatedId,
            read = false,
            createdAt = Timestamp.now()
        )).await()
        return ref.id
    }
}

package com.example.tinysteps_1.data.repository

import android.util.Log
import com.example.tinysteps_1.data.model.AppNotification
import com.example.tinysteps_1.data.model.BadgeAchievements
import com.example.tinysteps_1.data.model.Child
import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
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

    fun observeMyNotifications(): Flow<List<AppNotification>> = channelFlow {
        val user = Firebase.auth.currentUser ?: error("Sign in first")
        val uid = user.uid
        launch {
            notifications.whereEqualTo("recipientUid", uid).snapshots().collect { snapshot ->
                send(snapshot.toObjects<AppNotification>()
                    .sortedByDescending { it.createdAt?.seconds ?: 0L })
            }
        }
        if (!user.isAnonymous) {
            launch {
                while (Firebase.auth.currentUser?.uid == uid) {
                    try {
                        ChildRepository().getChildren(uid).collectLatest { children ->
                            coroutineScope {
                                children.forEach { child ->
                                    launch { observeBadgeAchievements(uid, child) }
                                }
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w("TinyStepsBadges", "Unable to observe children", e)
                    }
                    delay(5000)
                }
            }
        }
    }

    private suspend fun observeBadgeAchievements(uid: String, child: Child) {
        val confirmed = mutableSetOf<BadgeAchievements.Badge>()
        while (Firebase.auth.currentUser?.uid == uid) {
            try {
                TaskAssignmentRepository().getForChild(child.childId).collect { assignments ->
                    for (badge in BadgeAchievements.earned(assignments) - confirmed) {
                        createBadgeNotification(uid, child, badge)
                        confirmed.add(badge)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("TinyStepsBadges", "Unable to synchronize badge notifications", e)
            }
            delay(5000)
        }
    }

    private suspend fun createBadgeNotification(
        uid: String,
        child: Child,
        badge: BadgeAchievements.Badge
    ) {
        check(Firebase.auth.currentUser?.uid == uid && child.parentId == uid)
        val id = "badge_${child.childId}_${badge.key}"
        val ref = notifications.document(id)
        Firebase.firestore.runTransaction { tx ->
            if (!tx.get(ref).exists()) {
                tx.set(ref, mapOf(
                    "notificationId" to id,
                    "recipientUid" to uid,
                    "type" to "BADGE_EARNED",
                    "title" to "New Badge Earned!",
                    "description" to "${child.name} earned the ${badge.label} badge.",
                    "relatedId" to child.childId,
                    "read" to false,
                    "createdAt" to FieldValue.serverTimestamp()
                ))
            }
        }.await()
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

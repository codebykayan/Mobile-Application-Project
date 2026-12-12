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
    private val db = Firebase.firestore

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
                                    launch { observeCompletedTasks(uid, child) }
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
            launch { observeRewardHistory(uid) }
        }
    }

    private suspend fun observeCompletedTasks(uid: String, child: Child) {
        val confirmed = mutableSetOf<String>()
        while (Firebase.auth.currentUser?.uid == uid) {
            try {
                TaskAssignmentRepository().getForChild(child.childId).collect { assignments ->
                    for (assignment in assignments) {
                        if (assignment.status != "COMPLETED" || assignment.completedAt == null ||
                            assignment.assignmentId in confirmed) continue
                        try {
                            createTaskHistory(uid, assignment.assignmentId)
                            confirmed.add(assignment.assignmentId)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.w("TinyStepsNotifications", "Unable to save task notification", e)
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("TinyStepsNotifications", "Unable to observe completed tasks", e)
            }
            delay(5000)
        }
    }

    private suspend fun createTaskHistory(uid: String, assignmentId: String) {
        check(Firebase.auth.currentUser?.uid == uid)
        val id = "task_$assignmentId"
        val ref = notifications.document(id)
        db.runTransaction { tx ->
            if (!tx.get(ref).exists()) {
                val a = tx.get(db.collection("taskAssignments").document(assignmentId))
                val childId = a.getString("childId") ?: error("Missing child ID")
                val taskId = a.getString("taskId") ?: error("Missing task ID")
                val completedAt = a.getTimestamp("completedAt") ?: error("Missing completion date")
                check(a.getString("status") == "COMPLETED")
                val child = tx.get(db.collection("children").document(childId))
                val task = tx.get(db.collection("tasks").document(taskId))
                check(child.getString("parentId") == uid && task.getString("parentId") == uid)
                val name = child.getString("name") ?: error("Missing child name")
                val title = task.getString("title") ?: error("Missing task title")
                tx.set(ref, AppNotification(
                    notificationId = id,
                    recipientUid = uid,
                    type = "TASK_COMPLETED",
                    title = "Task Completed!",
                    description = "$name completed $title.",
                    relatedId = taskId,
                    read = false,
                    createdAt = completedAt
                ))
            }
        }.await()
    }

    private suspend fun observeRewardHistory(uid: String) {
        val confirmed = mutableSetOf<String>()
        while (Firebase.auth.currentUser?.uid == uid) {
            try {
                db.collection("rewardRequests").whereEqualTo("parentId", uid)
                    .snapshots().collect { snapshot ->
                        for (request in snapshot.documents) {
                            val events = mutableListOf("request")
                            if (request.getString("status") == "APPROVED") events.add("reward")
                            for (event in events) {
                                val id = "${event}_${request.id}"
                                if (id in confirmed) continue
                                try {
                                    createRewardHistory(uid, request.id, event)
                                    confirmed.add(id)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    Log.w("TinyStepsNotifications", "Unable to save reward notification", e)
                                }
                            }
                        }
                    }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("TinyStepsNotifications", "Unable to observe reward requests", e)
            }
            delay(5000)
        }
    }

    private suspend fun createRewardHistory(uid: String, requestId: String, event: String) {
        check(Firebase.auth.currentUser?.uid == uid)
        val id = "${event}_$requestId"
        val ref = notifications.document(id)
        db.runTransaction { tx ->
            if (!tx.get(ref).exists()) {
                val request = tx.get(db.collection("rewardRequests").document(requestId))
                check(request.getString("parentId") == uid)
                val childId = request.getString("childId") ?: error("Missing child ID")
                val child = tx.get(db.collection("children").document(childId))
                check(child.getString("parentId") == uid)
                val name = child.getString("name") ?: error("Missing child name")
                val rewardName = request.getString("rewardName") ?: error("Missing reward name")
                val approved = event == "reward"
                if (approved) check(request.getString("status") == "APPROVED")
                val date = request.getTimestamp(if (approved) "respondedAt" else "requestedAt")
                    ?: error("Missing reward date")
                tx.set(ref, AppNotification(
                    notificationId = id,
                    recipientUid = uid,
                    type = "REWARD_REQUEST",
                    title = if (approved) "Reward Earned!" else "Reward Request",
                    description = if (approved) "$name earned $rewardName." else "$name requested $rewardName.",
                    relatedId = requestId,
                    read = false,
                    createdAt = date
                ))
            }
        }.await()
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

        val snapshot = notifications
            .whereEqualTo("recipientUid", uid)
            .get()
            .await()

        snapshot.documents
            .filter { it.getBoolean("read") != true }
            .chunked(400)
            .forEach { group ->
                val batch = db.batch()
                group.forEach {
                    batch.update(it.reference, "read", true)
                }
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

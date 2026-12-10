package com.example.tinysteps_1.data.repository

import com.example.tinysteps_1.data.model.Task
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

class TaskRepository {
    private val tasks = Firebase.firestore.collection("tasks")

    private fun parentUid(): String {
        val user = Firebase.auth.currentUser ?: error("Sign in as a parent first")
        check(!user.isAnonymous) { "A child session cannot manage tasks" }
        return user.uid
    }

    fun getTasks(parentId: String): Flow<List<Task>> {
        require(parentId == parentUid()) { "Parent ID does not match" }
        return tasks.whereEqualTo("parentId", parentId)
            .orderBy("createdAt")
            .snapshots()
            .map { it.toObjects<Task>().filter { task -> !task.archived } }
    }

    suspend fun getTask(taskId: String): Task? {
        require(taskId.isNotBlank())
        val task = tasks.document(taskId).get().await().toObject<Task>()
        if (task != null) check(task.parentId == parentUid()) { "Not your task" }
        return task
    }

    suspend fun add(task: Task): String {
        require(task.title.isNotBlank())
        require(task.starsOnCompletion in 1..100) {
            "Stars must be between 1 and 100"
        }

        val uid = parentUid()

        require(task.parentId.isBlank() || task.parentId == uid) {
            "Parent ID does not match"
        }

        val doc = tasks.document()

        doc.set(
            task.copy(
                taskId = doc.id,
                parentId = uid,
                createdAt = Timestamp.now(),
                archived = false
            )
        ).await()

        return doc.id
    }

    suspend fun update(task: Task) {
        require(task.taskId.isNotBlank() && task.title.isNotBlank())
        require(task.starsOnCompletion in 1..100) { "Stars must be between 1 and 100" }
        val existing = getTask(task.taskId) ?: error("Task not found")
        check(!existing.archived) { "Cannot edit an archived task" }
        // After assignment, changing the payout could change the agreed reward.
        val assigned = Firebase.firestore.collection("taskAssignments")
            .whereEqualTo("taskId", task.taskId).limit(1).get().await()
        check(assigned.isEmpty || task.starsOnCompletion == existing.starsOnCompletion) {
            "Stars cannot be changed after a task is assigned"
        }
        tasks.document(task.taskId).update(mapOf(
            "title" to task.title,
            "description" to task.description,
            "starsOnCompletion" to task.starsOnCompletion
        )).await()
    }

    suspend fun archiveTask(taskId: String) {
        val existing = getTask(taskId) ?: error("Task not found")
        if (!existing.archived) tasks.document(taskId).update("archived", true).await()
    }
    suspend fun getAssignedTask(taskId: String): Task? {
        require(taskId.isNotBlank())

        val child = ChildRepository().getLinkedChild()
            ?: error("Linked child not found")

        val assignmentId = "${taskId}_${child.childId}"

        val assignment = Firebase.firestore
            .collection("taskAssignments")
            .document(assignmentId)
            .get()
            .await()

        check(
            assignment.exists() &&
                    assignment.getString("childId") == child.childId &&
                    assignment.getString("taskId") == taskId
        ) {
            "This task is not assigned to this child"
        }

        return tasks.document(taskId)
            .get()
            .await()
            .toObject<Task>()
    }
}

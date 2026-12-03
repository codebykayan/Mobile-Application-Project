package com.example.tinysteps_1.data.repository

import com.example.tinysteps_1.data.model.TaskAssignment
import com.example.tinysteps_1.data.model.TaskStatus
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.firestore
import com.google.firebase.firestore.snapshots
import com.google.firebase.firestore.toObjects
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class TaskAssignmentRepository {
    private val db = Firebase.firestore
    private val assignments = db.collection("taskAssignments")

    private fun parentUid(): String {
        val user = Firebase.auth.currentUser ?: error("Sign in as a parent first")
        check(!user.isAnonymous) { "Child session cannot manage assignments yet" }
        return user.uid
    }

    private suspend fun verifyOwnership(taskId: String, childId: String) {
        val uid = parentUid()
        val task = db.collection("tasks").document(taskId).get().await()
        val child = db.collection("children").document(childId).get().await()
        check(task.exists() && task.getString("parentId") == uid) { "Not your task" }
        check(child.exists() && child.getString("parentId") == uid) { "Not your child" }
        check(task.getBoolean("archived") != true) { "Task is archived" }
        check(child.getBoolean("isArchived") != true &&
                child.getBoolean("archived") != true) {
            "Child is archived"
        }
    }

    fun getForChild(childId: String): Flow<List<TaskAssignment>> {
        require(childId.isNotBlank())
        return assignments.whereEqualTo("childId", childId)
            .snapshots().map { it.toObjects<TaskAssignment>() }
    }

    fun getForTask(taskId: String): Flow<List<TaskAssignment>> {
        require(taskId.isNotBlank())
        return assignments.whereEqualTo("taskId", taskId)
            .snapshots().map { it.toObjects<TaskAssignment>() }
    }

    suspend fun assign(taskId: String, childId: String) {
        require(taskId.isNotBlank() && childId.isNotBlank())
        require('_' !in taskId && '_' !in childId)
        verifyOwnership(taskId, childId)
        val id = "${taskId}_${childId}"
        val ref = assignments.document(id)
        db.runTransaction { tx ->
            if (!tx.get(ref).exists()) {
                tx.set(ref, TaskAssignment(
                    assignmentId = id, taskId = taskId, childId = childId,
                    assignedAt = Timestamp.now(), status = TaskStatus.TO_DO.name
                ))
            }
        }.await()
    }

    suspend fun updateStatus(assignmentId: String, status: TaskStatus,
                             completedAt: Timestamp? = null) {
        require(assignmentId.isNotBlank())
        if (status == TaskStatus.COMPLETED) {
            // One authoritative path: finish all steps and award stars atomically.
            StepProgressRepository().completeAssignment(assignmentId)
            return
        }
        val ref = assignments.document(assignmentId)
        val assignment = ref.get().await()
        check(assignment.exists()) { "Assignment not found" }
        verifyOwnership(assignment.getString("taskId") ?: error("Task missing"),
            assignment.getString("childId") ?: error("Child missing"))
        val previous = assignment.getString("status")
        check(previous != TaskStatus.COMPLETED.name || status == TaskStatus.COMPLETED) {
            "Completed assignment cannot be reopened"
        }
        ref.update(mapOf(
            "status" to status.name,
            "completedAt" to if (status == TaskStatus.COMPLETED) completedAt ?: Timestamp.now() else null
        )).await()
    }
}

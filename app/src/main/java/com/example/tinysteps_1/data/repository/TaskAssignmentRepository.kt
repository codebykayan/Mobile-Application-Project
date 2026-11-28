
package com.example.tinysteps_1.data.repository

import com.example.tinysteps_1.data.model.TaskAssignment
import com.example.tinysteps_1.data.model.TaskStatus
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.firestore.firestore
import com.google.firebase.firestore.snapshots
import com.google.firebase.firestore.toObjects
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class TaskAssignmentRepository {

    private val assignments =
        Firebase.firestore.collection("taskAssignments")

    // Get assignments for one child
    fun getForChild(childId: String): Flow<List<TaskAssignment>> {
        return assignments
            .whereEqualTo("childId", childId)
            .snapshots()
            .map { it.toObjects<TaskAssignment>() }
    }

    // Get children assigned to one task
    fun getForTask(taskId: String): Flow<List<TaskAssignment>> {
        return assignments
            .whereEqualTo("taskId", taskId)
            .snapshots()
            .map { it.toObjects<TaskAssignment>() }
    }

    // Assign a task to a child
    suspend fun assign(taskId: String, childId: String) {
        require(taskId.isNotBlank())
        require(childId.isNotBlank())
        require("_" !in taskId && "_" !in childId)

        val assignmentId = "${taskId}_${childId}"
        val document = assignments.document(assignmentId)

        // Prevent resetting an existing assignment
        Firebase.firestore.runTransaction { transaction ->
            val existing = transaction.get(document)

            if (!existing.exists()) {
                transaction.set(
                    document,
                    TaskAssignment(
                        assignmentId = assignmentId,
                        taskId = taskId,
                        childId = childId,
                        assignedAt = Timestamp.now(),
                        status = TaskStatus.TO_DO.name
                    )
                )
            }
        }.await()
    }

    // Update task status
    suspend fun updateStatus(
        assignmentId: String,
        status: TaskStatus,
        completedAt: Timestamp? = null
    ) {
        require(assignmentId.isNotBlank())

        assignments.document(assignmentId)
            .update(
                mapOf(
                    "status" to status.name,
                    "completedAt" to if (
                        status == TaskStatus.COMPLETED
                    ) completedAt ?: Timestamp.now() else null
                )
            ).await()
    }
}

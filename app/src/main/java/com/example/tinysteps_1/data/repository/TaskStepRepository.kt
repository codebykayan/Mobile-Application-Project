package com.example.tinysteps_1.data.repository

import com.example.tinysteps_1.data.model.TaskStep
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.firestore
import com.google.firebase.firestore.snapshots
import com.google.firebase.firestore.toObjects
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class TaskStepRepository {
    private val db = Firebase.firestore
    private val steps = db.collection("taskSteps")

    private suspend fun checkOwner(taskId: String) {
        val user = Firebase.auth.currentUser ?: error("Sign in as a parent first")
        check(!user.isAnonymous)
        val task = db.collection("tasks").document(taskId).get().await()
        check(task.exists() && task.getString("parentId") == user.uid) { "Not your task" }
        check(task.getBoolean("archived") != true) { "Task is archived" }
    }

    fun getSteps(taskId: String): Flow<List<TaskStep>> {
        require(taskId.isNotBlank())
        return steps.whereEqualTo("taskId", taskId)
            .orderBy("stepNumber")
            .snapshots()
            .map { it.toObjects<TaskStep>() }
    }

    // Keeps stable step IDs so StepProgress references remain valid.
    suspend fun saveSteps(taskId: String, taskSteps: List<TaskStep>) {
        require(taskId.isNotBlank())
        require(taskSteps.isNotEmpty())
        require(taskSteps.all { it.instruction.isNotBlank() })
        checkOwner(taskId)

        val existing = steps.whereEqualTo("taskId", taskId).get().await()
            .documents.sortedBy { it.getLong("stepNumber") ?: Long.MAX_VALUE }
        val assigned = db.collection("taskAssignments")
            .whereEqualTo("taskId", taskId).limit(1).get().await().isEmpty.not()

        // Changing step count after assignment can orphan child progress.
        check(!assigned || existing.size == taskSteps.size) {
            "Cannot change the number of steps after a task is assigned"
        }
        val writes = maxOf(existing.size, taskSteps.size)
        require(writes <= 500) { "Too many steps for one Firestore batch" }

        val batch = db.batch()
        taskSteps.forEachIndexed { index, input ->
            val reference = existing.getOrNull(index)?.reference ?: steps.document()
            batch.set(reference, input.copy(
                stepId = reference.id,
                taskId = taskId,
                stepNumber = index + 1
            ))
        }
        existing.drop(taskSteps.size).forEach { batch.delete(it.reference) }
        batch.commit().await()
    }
}

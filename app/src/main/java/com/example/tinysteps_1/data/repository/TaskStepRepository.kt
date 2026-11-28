
package com.example.tinysteps_1.data.repository

import com.example.tinysteps_1.data.model.TaskStep
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore
import com.google.firebase.firestore.snapshots
import com.google.firebase.firestore.toObjects
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class TaskStepRepository {

    private val db = Firebase.firestore
    private val steps = db.collection("taskSteps")

    // Get task steps in the correct order
    fun getSteps(taskId: String): Flow<List<TaskStep>> {
        return steps
            .whereEqualTo("taskId", taskId)
            .orderBy("stepNumber")
            .snapshots()
            .map { snapshot -> snapshot.toObjects<TaskStep>() }
    }

    // Save all steps for a task
    suspend fun saveSteps(taskId: String, taskSteps: List<TaskStep>) {
        require(taskId.isNotBlank())
        require(taskSteps.isNotEmpty())
        require(taskSteps.size <= 500)

        val existing = steps
            .whereEqualTo("taskId", taskId)
            .get()
            .await()

        val batch = db.batch()

        // Remove old steps before saving the new list
        existing.documents.forEach { document ->
            batch.delete(document.reference)
        }

        // Save steps with ordered numbers
        taskSteps.forEachIndexed { index, step ->
            require(step.instruction.isNotBlank())

            val document = steps.document()

            batch.set(
                document,
                step.copy(
                    stepId = document.id,
                    taskId = taskId,
                    stepNumber = index + 1
                )
            )
        }

        batch.commit().await()
    }
}


package com.example.tinysteps_1.data.repository

import com.example.tinysteps_1.data.model.StepProgress
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.firestore.firestore
import com.google.firebase.firestore.snapshots
import com.google.firebase.firestore.toObjects
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class StepProgressRepository {

    private val progress =
        Firebase.firestore.collection("stepProgress")

    // Observe progress for one task assignment
    fun getProgress(
        assignmentId: String
    ): Flow<List<StepProgress>> {
        return progress
            .whereEqualTo("assignmentId", assignmentId)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects<StepProgress>()
            }
    }

    // Mark a step as completed
    suspend fun markDone(
        assignmentId: String,
        stepId: String
    ) {
        require(assignmentId.isNotBlank())
        require(stepId.isNotBlank())

        val progressId = "${assignmentId}_${stepId}"

        val stepProgress = StepProgress(
            progressId = progressId,
            assignmentId = assignmentId,
            stepId = stepId,
            completed = true,
            completedAt = Timestamp.now()
        )

        progress.document(progressId)
            .set(stepProgress)
            .await()
    }
}

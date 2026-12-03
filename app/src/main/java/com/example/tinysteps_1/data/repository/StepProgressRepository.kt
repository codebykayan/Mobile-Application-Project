package com.example.tinysteps_1.data.repository

import com.example.tinysteps_1.data.model.StepProgress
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

class StepProgressRepository {
    private val db = Firebase.firestore
    private val progress = db.collection("stepProgress")

    fun getProgress(assignmentId: String): Flow<List<StepProgress>> {
        require(assignmentId.isNotBlank())
        return progress.whereEqualTo("assignmentId", assignmentId)
            .snapshots().map { it.toObjects<StepProgress>() }
    }

    /** Records a step and atomically awards the parent-selected stars on the last step. */
    suspend fun markDone(assignmentId: String, stepId: String) {
        require(stepId.isNotBlank())
        recordAndFinalize(assignmentId, stepId)
    }

    /** Used when a caller explicitly wants to finish an assignment. All steps must be done. */
    suspend fun completeAssignment(assignmentId: String) {
        recordAndFinalize(assignmentId, null)
    }

    private suspend fun recordAndFinalize(assignmentId: String, targetStepId: String?) {
        require(assignmentId.isNotBlank())
        val user = Firebase.auth.currentUser ?: error("Sign in first")
        // Verify anonymous device pairing before recording progress.
        val pairing = if (user.isAnonymous) {
            db.collection("pairingRequests").document(user.uid).get().await()
        } else null

        val assignmentRef = db.collection("taskAssignments").document(assignmentId)
        val initial = assignmentRef.get().await()
        check(initial.exists()) { "Assignment not found" }
        val taskId = initial.getString("taskId") ?: error("Missing task ID")
        val childId = initial.getString("childId") ?: error("Missing child ID")
        val parentId = if (user.isAnonymous) {
            check(pairing?.getString("status") == "approved") { "Device is not paired" }
            check(pairing.getString("deviceUid") == user.uid) { "Invalid device" }
            check(pairing.getString("childId") == childId) { "Wrong child" }
            pairing.getString("parentId") ?: error("Missing parent ID")
        } else user.uid

        // Firestore transactions cannot execute collection queries. We query the immutable
        // assignment's step IDs first, and re-read/validate each document in the transaction.
        // TaskStepRepository prevents changing step count after assignment.
        val stepQuery = db.collection("taskSteps")
            .whereEqualTo("taskId", taskId).get().await()
        val stepIds = stepQuery.documents.map { it.id }
        check(stepIds.isNotEmpty()) { "Task has no steps" }
        check(stepIds.size <= 100) { "Too many steps to complete atomically" }
        if (targetStepId != null) {
            require(targetStepId in stepIds) { "Step does not belong to this task" }
        }

        val taskRef = db.collection("tasks").document(taskId)
        val childRef = db.collection("children").document(childId)
        val balanceRef = db.collection("starBalances").document(childId)
        val stepRefs = stepIds.map { db.collection("taskSteps").document(it) }
        val progressRefs = stepIds.map { progress.document("${assignmentId}_${it}") }

        db.runTransaction { tx ->
            // Every read happens before the first write, as Firestore requires.
            val assignment = tx.get(assignmentRef)
            val task = tx.get(taskRef)
            val child = tx.get(childRef)
            val balance = tx.get(balanceRef)
            val steps = stepRefs.map { tx.get(it) }
            val progressDocs = progressRefs.map { tx.get(it) }

            check(assignment.exists() && assignment.getString("taskId") == taskId &&
                    assignment.getString("childId") == childId) { "Assignment changed" }
            check(task.exists() && task.getString("parentId") == parentId) { "Not your task" }
            check(child.exists() && child.getString("parentId") == parentId) { "Not your child" }
            check(task.getBoolean("archived") != true) { "Task is archived" }
            check(child.getBoolean("archived") != true) { "Child is archived" }
            check(steps.all { it.exists() && it.getString("taskId") == taskId }) {
                "Task steps have changed"
            }

            if (assignment.getString("status") != TaskStatus.COMPLETED.name) {
                val done = progressDocs.map { it.getBoolean("completed") == true }.toMutableList()
                if (targetStepId != null) {
                    val index = stepIds.indexOf(targetStepId)
                    if (!done[index]) {
                        tx.set(progressRefs[index], StepProgress(
                            progressId = progressRefs[index].id,
                            assignmentId = assignmentId,
                            stepId = targetStepId,
                            completed = true,
                            completedAt = Timestamp.now()
                        ))
                        done[index] = true
                    }
                }

                if (done.all { it }) {
                    // Old tasks without this field default to 10 stars.
                    val stars = (task.getLong("starsOnCompletion") ?: 10L).toInt()
                    check(stars in 1..100) { "Invalid configured star amount" }
                    val available = balance.getLong("availableStars") ?: 0L
                    val earned = balance.getLong("earnedStars") ?: 0L
                    check(!balance.exists() ||
                            (balance.getString("parentId") == parentId &&
                                    balance.getString("childId") == childId)) { "Invalid star balance owner" }

                    if (balance.exists()) {
                        tx.update(balanceRef, mapOf(
                            "availableStars" to available + stars,
                            "earnedStars" to earned + stars,
                            "lastAwardedAssignmentId" to assignmentId
                        ))
                    } else {
                        tx.set(balanceRef, mapOf(
                            "childId" to childId,
                            "parentId" to parentId,
                            "availableStars" to stars,
                            "earnedStars" to stars,
                            "spentStars" to 0,
                            "lastAwardedAssignmentId" to assignmentId
                        ))
                    }
                    tx.update(assignmentRef, mapOf(
                        "status" to TaskStatus.COMPLETED.name,
                        "completedAt" to Timestamp.now()
                    ))
                } else if (assignment.getString("status") == TaskStatus.TO_DO.name) {
                    if (targetStepId != null) {
                        tx.update(assignmentRef, "status", TaskStatus.IN_PROGRESS.name)
                    } else {
                        error("Complete all task steps first")
                    }
                } else if (targetStepId == null) {
                    error("Complete all task steps first")
                }
            }
        }.await()
    }
}

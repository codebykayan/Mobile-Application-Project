package com.example.tinysteps_1.data.repository

import com.example.tinysteps_1.data.model.Task
import com.example.tinysteps_1.data.model.TaskStep
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.firestore
import com.google.firebase.firestore.snapshots
import com.google.firebase.firestore.toObjects
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import com.example.tinysteps_1.data.model.StepImageCodec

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

    suspend fun saveSteps(taskId: String, taskSteps: List<TaskStep>, editedTask: Task? = null) {
        require(taskId.isNotBlank())
        require(taskSteps.size <= 100)
        require(taskSteps.all { it.instruction.isNotBlank() })
        require(taskSteps.map { it.stepId }.distinct().size == taskSteps.size)
        checkOwner(taskId)

        val taskRef = db.collection("tasks").document(taskId)
        val before = taskRef.get().await()
        val revision = before.getLong("stepsRevision") ?: 0L
        val existing = steps.whereEqualTo("taskId", taskId).get().await()
            .documents.associateBy { it.id }
        val retained = taskSteps.map { it.stepId }.toSet()
        val removed = existing.filterKeys { it !in retained }.values
        val refs = taskSteps.map { input ->
            existing[input.stepId]?.reference ?: steps.document()
        }

        require(taskSteps.size + removed.size + 1 <= 500)
        if (editedTask != null) {
            require(editedTask.taskId == taskId && editedTask.title.isNotBlank())
            require(editedTask.starsOnCompletion.toLong() == before.getLong("starsOnCompletion")) {
                "Stars cannot be changed after a task is assigned"
            }
        }

        taskSteps.forEach { step ->
            val image = step.imageUri
            if (StepImageCodec.isEncoded(image)) {
                require(image!!.length <= StepImageCodec.MAX_ENCODED_LENGTH) { "Step photo is too large" }
            } else if (image != null && !image.startsWith("https://")) {
                require(existing[step.stepId]?.getString("imageUri") == image) {
                    "Choose the step photo again before saving"
                }
            }
        }
        require(taskSteps.sumOf { it.imageUri?.length ?: 0 } <= 5_000_000) { "Task photos are too large" }

        db.runTransaction { tx ->
            val current = tx.get(taskRef)
            check(current.exists() && current.getBoolean("archived") != true)
            check(current.getString("parentId") == Firebase.auth.currentUser?.uid)
            check((current.getLong("stepsRevision") ?: 0L) == revision) {
                "Task changed. Reopen it and try again."
            }
            val updates = mutableMapOf<String, Any>("stepsRevision" to revision + 1)
            if (editedTask != null) {
                check(current.getLong("starsOnCompletion") == editedTask.starsOnCompletion.toLong())
                updates["title"] = editedTask.title
                updates["description"] = editedTask.description.orEmpty()
            }
            tx.update(taskRef, updates)
            taskSteps.forEachIndexed { index, input ->
                val ref = refs[index]
                tx.set(ref, input.copy(
                    stepId = ref.id,
                    taskId = taskId,
                    stepNumber = index + 1
                ))
            }
            removed.forEach { tx.delete(it.reference) }
        }.await()
    }
}

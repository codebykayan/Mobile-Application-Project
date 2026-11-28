
package com.example.tinysteps_1.data.repository

import com.example.tinysteps_1.data.model.Task
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore
import com.google.firebase.firestore.snapshots
import com.google.firebase.firestore.toObjects
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class TaskRepository {

    private val tasks = Firebase.firestore.collection("tasks")

    // Get all tasks created by a parent
    fun getTasks(parentId: String): Flow<List<Task>> {
        return tasks
            .whereEqualTo("parentId", parentId)
            .orderBy("createdAt")
            .snapshots()
            .map { snapshot -> snapshot.toObjects<Task>() }
    }

    // Get one task by its ID
    suspend fun getTask(taskId: String): Task? {
        return tasks.document(taskId)
            .get()
            .await()
            .toObject(Task::class.java)
    }

    // Create a new task
    suspend fun add(task: Task) {
        require(task.parentId.isNotBlank())
        require(task.title.isNotBlank())

        val document = tasks.document()

        document.set(
            task.copy(
                taskId = document.id,
                createdAt = com.google.firebase.Timestamp.now()
            )
        ).await()
    }

    // Update an existing task
    suspend fun update(task: Task) {
        require(task.taskId.isNotBlank())
        require(task.title.isNotBlank())

        tasks.document(task.taskId)
            .update(
                mapOf(
                    "title" to task.title,
                    "description" to task.description
                )
            ).await()
    }
}

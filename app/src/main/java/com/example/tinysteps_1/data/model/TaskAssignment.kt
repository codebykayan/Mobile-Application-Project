
package com.example.tinysteps_1.data.model

import com.google.firebase.Timestamp

data class TaskAssignment(
    val assignmentId: String = "",
    val taskId: String = "",
    val childId: String = "",
    val assignedAt: Timestamp? = null,
    val status: String = "TO_DO",
    val completedAt: Timestamp? = null
)

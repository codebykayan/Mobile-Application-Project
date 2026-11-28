
package com.example.tinysteps_1.data.model

import com.google.firebase.Timestamp

data class StepProgress(
    val progressId: String = "",
    val assignmentId: String = "",
    val stepId: String = "",
    val completed: Boolean = false,
    val completedAt: Timestamp? = null
)

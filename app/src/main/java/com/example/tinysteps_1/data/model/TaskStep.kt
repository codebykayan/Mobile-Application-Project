
package com.example.tinysteps_1.data.model

data class TaskStep(
    val stepId: String = "",
    val taskId: String = "",
    val stepNumber: Int = 1,
    val instruction: String = "",
    val detail: String? = null,
    val imageUri: String? = null
)

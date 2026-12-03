
package com.example.tinysteps_1.data.model

import com.google.firebase.Timestamp

data class Task(
    val taskId: String = "",
    val parentId: String = "",
    val title: String = "",
    val description: String? = null,
    val createdAt: Timestamp? = null,
    val archived: Boolean = false,
    // Parent-configurable stars awarded once per completed assignment.
    val starsOnCompletion: Int = 10
)


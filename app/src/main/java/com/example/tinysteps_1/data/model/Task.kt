
package com.example.tinysteps_1.data.model

import com.google.firebase.Timestamp

data class Task(
    val taskId: String = "",
    val parentId: String = "",
    val title: String = "",
    val description: String? = null,
    val createdAt: Timestamp? = null
)


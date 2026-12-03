package com.example.tinysteps_1.data.model

import com.google.firebase.Timestamp

/** A reward created by a parent and offered to selected children. */
data class Reward(
    val rewardId: String = "",
    val parentId: String = "",
    val name: String = "",
    val image: String = "🍦",
    val starsRequired: Int = 5,
    val childIds: List<String> = emptyList(),
    val archived: Boolean = false,
    val createdAt: Timestamp? = null
)

package com.example.tinysteps_1.data.model

import com.google.firebase.Timestamp

/** Status: PENDING, APPROVED, REJECTED. */
data class RewardRequest(
    val requestId: String = "",
    val parentId: String = "",
    val childId: String = "",
    val rewardId: String = "",
    val rewardName: String = "",
    val rewardImage: String = "",
    val starsRequired: Int = 0,
    val status: String = "PENDING",
    val parentMessage: String = "",
    val requestedAt: Timestamp? = null,
    val respondedAt: Timestamp? = null
)

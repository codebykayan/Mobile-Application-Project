package com.example.tinysteps_1.data.model

/** One balance document per child. The document ID is childId. */
data class StarBalance(
    val childId: String = "",
    val parentId: String = "",
    val availableStars: Int = 0,
    val earnedStars: Int = 0,
    val spentStars: Int = 0
)

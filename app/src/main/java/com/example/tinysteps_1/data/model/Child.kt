
package com.example.tinysteps_1.data.model

data class Child(
    val childId: String = "",
    val parentId: String = "",
    val name: String = "",
    val age: Int = 0,
    val avatarColor: Long = 0xFFFFE3A3,
    val favoriteColor: Long = 0xFF2563EBL,
    val isArchived: Boolean = false,
    val buddyId: String = "",
    val language: String = "en"
)

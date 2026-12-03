package com.example.tinysteps_1.data.model

import com.google.firebase.Timestamp

/** Mirrors the notification types presented by NotificationsScreen. */
data class AppNotification(
    val notificationId: String = "",
    val recipientUid: String = "",
    val type: String = "",
    val title: String = "",
    val description: String = "",
    val relatedId: String = "",
    val read: Boolean = false,
    val createdAt: Timestamp? = null
)

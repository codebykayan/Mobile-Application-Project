
package com.example.tinysteps_1.data.model

import com.google.firebase.Timestamp

data class PairingRequest(
    val requestId: String = "",
    val codeHash: String = "",
    val deviceUid: String = "",
    val childId: String = "",
    val parentId: String = "",
    val status: String = "pending",
    val createdAt: Timestamp? = null,
    val approvedAt: Timestamp? = null
)

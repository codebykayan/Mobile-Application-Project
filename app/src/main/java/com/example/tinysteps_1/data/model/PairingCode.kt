package com.example.tinysteps_1.data.model

import com.google.firebase.Timestamp

data class PairingCode(
    val pairingId: String = "",
    val childId: String = "",
    val codeHash: String = "",
    val expiresAt: Timestamp? = null,
    val usedAt: Timestamp? = null,
    val usedBy: String = ""
)

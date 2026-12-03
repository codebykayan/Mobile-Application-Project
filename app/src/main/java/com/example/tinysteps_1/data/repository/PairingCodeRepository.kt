package com.example.tinysteps_1.data.repository

import com.example.tinysteps_1.data.model.PairingCode
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.tasks.await
import java.security.MessageDigest

/** Parent-side pairing code operations. The code is never saved in plaintext. */
class PairingCodeRepository {
    private val db = Firebase.firestore
    private val codes = db.collection("pairingCodes")

    companion object {
        fun hashCode(code: String): String {
            require(code.matches(Regex("[0-9]{6}"))) { "Pairing code must contain six digits" }
            return MessageDigest.getInstance("SHA-256")
                .digest(code.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        }
    }

    /** Keep the existing API for future LinkDeviceScreen integration. */
    suspend fun createCode(childId: String, codeHash: String, expiresAt: Timestamp) {
        require(childId.isNotBlank())
        require(codeHash.matches(Regex("[a-f0-9]{64}")))
        val parent = Firebase.auth.currentUser ?: error("Parent must be signed in")
        check(!parent.isAnonymous) { "A parent account is required" }
        val child = db.collection("children").document(childId).get().await()
        check(child.exists() && child.getString("parentId") == parent.uid) {
            "Child does not belong to this parent"
        }
        val now = Timestamp.now()
        require(expiresAt > now && expiresAt.seconds <= now.seconds + 600) {
            "Pairing code must expire within 10 minutes"
        }
        // Document id is deterministic so the parent can locate its inbox by hash.
        // Only the owning parent can read this document under Firestore Rules.
        codes.document(codeHash).set(
            PairingCode(
                pairingId = codeHash,
                childId = childId,
                codeHash = codeHash,
                expiresAt = expiresAt
            )
        ).await()
    }

    /** Parent-only lookup. The anonymous child must NOT call this method. */
    suspend fun findValid(codeHash: String): PairingCode? {
        require(codeHash.matches(Regex("[a-f0-9]{64}")))
        val result = codes.document(codeHash).get().await()
            .toObject(PairingCode::class.java) ?: return null
        return result.takeIf {
            it.usedAt == null && it.expiresAt != null && it.expiresAt > Timestamp.now()
        }
    }

    /** A code must be consumed atomically with approving its corresponding request. */
    @Deprecated("Use PairingRequestRepository.approveRequest to consume the code atomically")
    suspend fun markUsed(pairingId: String): Unit {
        throw UnsupportedOperationException(
            "Call PairingRequestRepository.approveRequest instead"
        )
    }
}

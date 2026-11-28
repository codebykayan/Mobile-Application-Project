
package com.example.tinysteps_1.data.repository

import com.example.tinysteps_1.data.model.PairingCode
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.tasks.await

class PairingCodeRepository {

    private val codes =
        Firebase.firestore.collection("pairingCodes")

    // Store a new pairing record
    suspend fun createCode(
        childId: String,
        codeHash: String,
        expiresAt: Timestamp
    ) {
        require(childId.isNotBlank())
        require(codeHash.isNotBlank())

        val document = codes.document()

        val pairingCode = PairingCode(
            pairingId = document.id,
            childId = childId,
            codeHash = codeHash,
            expiresAt = expiresAt,
            usedAt = null
        )

        document.set(pairingCode).await()
    }

    // Find an unused, unexpired pairing code
    suspend fun findValid(
        codeHash: String
    ): PairingCode? {
        require(codeHash.isNotBlank())

        val results = codes
            .whereEqualTo("codeHash", codeHash)
            .get()
            .await()

        val now = Timestamp.now()

        return results.documents
            .mapNotNull { it.toObject(PairingCode::class.java) }
            .firstOrNull { code ->
                code.usedAt == null &&
                        code.expiresAt != null &&
                        code.expiresAt > now
            }
    }

    // Mark a pairing code as used
    suspend fun markUsed(pairingId: String) {
        require(pairingId.isNotBlank())

        val document = codes.document(pairingId)

        Firebase.firestore.runTransaction { transaction ->
            val snapshot = transaction.get(document)

            val code = snapshot.toObject(PairingCode::class.java)
                ?: throw IllegalStateException(
                    "Pairing code not found"
                )

            check(code.usedAt == null) {
                "Pairing code already used"
            }

            check(
                code.expiresAt != null &&
                        code.expiresAt > Timestamp.now()
            ) {
                "Pairing code expired"
            }

            transaction.update(
                document,
                "usedAt",
                Timestamp.now()
            )
        }.await()
    }
}

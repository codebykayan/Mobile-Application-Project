
package com.example.tinysteps_1.data.repository

import com.example.tinysteps_1.data.model.PairingRequest
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.firestore
import com.google.firebase.firestore.snapshots
import com.google.firebase.firestore.toObject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class PairingRequestRepository {

    private val auth = Firebase.auth
    private val requests =
        Firebase.firestore.collection("pairingRequests")

    // Create a pending request for the current device
    suspend fun createRequest(
        codeHash: String
    ): String {
        require(codeHash.length == 64) {
            "Invalid code hash"
        }

        val user = auth.currentUser
            ?: throw IllegalStateException(
                "Sign in anonymously first"
            )

        check(user.isAnonymous) {
            "Only an anonymous child session can create a pairing request"
        }


        val document = requests.document(user.uid)

        val request = PairingRequest(
            requestId = document.id,
            codeHash = codeHash,
            deviceUid = user.uid,
            status = "pending",
            createdAt = Timestamp.now()
        )

        document.set(request).await()

        return document.id
    }

    // Observe the status of a pairing request
    fun observeRequest(
        requestId: String
    ): Flow<PairingRequest?> {
        require(requestId.isNotBlank())

        return requests.document(requestId)
            .snapshots()
            .map { snapshot ->
                snapshot.toObject<PairingRequest>()
            }
    }

    // Approve a child's device pairing request
    suspend fun approveRequest(
        requestId: String,
        childId: String
    ) {
        require(requestId.isNotBlank())
        require(childId.isNotBlank())

        val parent = auth.currentUser
            ?: throw IllegalStateException(
                "Parent must be signed in"
            )

        check(!parent.isAnonymous) {
            "Only a parent can approve pairing requests"
        }

        requests.document(requestId)
            .update(
                mapOf(
                    "status" to "approved",
                    "parentId" to parent.uid,
                    "childId" to childId,
                    "approvedAt" to Timestamp.now()
                )
            )
            .await()
    }

    // Get a pairing request by its ID
    suspend fun getRequest(
        requestId: String
    ): PairingRequest? {
        require(requestId.isNotBlank())

        val snapshot = requests.document(requestId)
            .get()
            .await()

        return snapshot.toObject(PairingRequest::class.java)
    }

}

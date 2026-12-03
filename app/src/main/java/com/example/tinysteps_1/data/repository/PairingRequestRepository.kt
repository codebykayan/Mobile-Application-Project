package com.example.tinysteps_1.data.repository

import com.example.tinysteps_1.data.model.PairingCode
import com.example.tinysteps_1.data.model.PairingRequest
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.firestore
import com.google.firebase.firestore.snapshots
import com.google.firebase.firestore.toObject
import com.google.firebase.firestore.toObjects
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class PairingRequestRepository {
    private val db = Firebase.firestore
    private val auth = Firebase.auth
    private val requests = db.collection("pairingRequests")
    private val codes = db.collection("pairingCodes")

    /** Called on a child's anonymously signed-in device. */
    suspend fun createRequest(codeHash: String): String {
        require(codeHash.matches(Regex("[a-f0-9]{64}"))) { "Invalid pairing code hash" }
        val user = auth.currentUser ?: error("Sign in anonymously first")
        check(user.isAnonymous) { "Only an anonymous child session can create a request" }

        val request = PairingRequest(
            requestId = user.uid,
            codeHash = codeHash,
            deviceUid = user.uid,
            status = "pending",
            createdAt = Timestamp.now()
        )
        val root = requests.document(user.uid)
        val inbox = codes.document(codeHash).collection("requests").document(user.uid)
        // Both copies must exist together; rules verify their consistency.
        db.batch().apply {
            set(root, request)
            set(inbox, request)
        }.commit().await()
        return user.uid
    }

    /** Called on the child's device to observe the existing request id. */
    fun observeRequest(requestId: String): Flow<PairingRequest?> {
        require(requestId.isNotBlank())
        val user = auth.currentUser ?: error("Sign in first")
        check(user.isAnonymous && user.uid == requestId) {
            "A device can only observe its own pairing request"
        }
        return requests.document(requestId).snapshots().map { it.toObject<PairingRequest>() }
    }

    /** Called by a parent using the hash of the code currently displayed on the parent device. */
    fun observePendingRequests(codeHash: String): Flow<List<PairingRequest>> {
        require(codeHash.matches(Regex("[a-f0-9]{64}")))
        val user = auth.currentUser ?: error("Parent must sign in")
        check(!user.isAnonymous) { "Parent account is required" }
        return codes.document(codeHash).collection("requests")
            .snapshots().map { it.toObjects<PairingRequest>().filter { req -> req.status == "pending" } }
    }

    /** Parent approves and consumes the 10-minute code in one transaction. */
    suspend fun approveRequest(requestId: String, childId: String) {
        require(requestId.isNotBlank() && childId.isNotBlank())
        val parent = auth.currentUser ?: error("Parent must sign in")
        check(!parent.isAnonymous) { "Parent account is required" }
        val rootRef = requests.document(requestId)
        val childRef = db.collection("children").document(childId)

        db.runTransaction { tx ->
            val root = tx.get(rootRef).toObject(PairingRequest::class.java)
                ?: error("Request does not exist")
            val codeRef = codes.document(root.codeHash)
            val inboxRef = codeRef.collection("requests").document(requestId)
            val code = tx.get(codeRef).toObject(PairingCode::class.java)
                ?: error("Pairing code does not exist")
            val child = tx.get(childRef)
            val inbox = tx.get(inboxRef).toObject(PairingRequest::class.java)
                ?: error("Pending request inbox is missing")

            check(root.status == "pending" && inbox.status == "pending") { "Request already processed" }
            check(root.requestId == requestId && root.deviceUid == requestId) { "Invalid device identity" }
            check(inbox.codeHash == root.codeHash && inbox.deviceUid == root.deviceUid) { "Request mismatch" }
            check(code.codeHash == root.codeHash && code.childId == childId) { "Code belongs to another child" }
            check(code.usedAt == null && code.expiresAt != null && code.expiresAt > Timestamp.now()) {
                "Code is expired or already used"
            }
            check(child.exists() && child.getString("parentId") == parent.uid) {
                "Child does not belong to this parent"
            }

            val approved = mapOf(
                "status" to "approved",
                "parentId" to parent.uid,
                "childId" to childId,
                "approvedAt" to FieldValue.serverTimestamp()
            )
            tx.update(rootRef, approved)
            tx.update(inboxRef, approved)
            tx.update(codeRef, mapOf(
                "usedAt" to FieldValue.serverTimestamp(),
                "usedBy" to requestId
            ))
        }.await()
    }

    suspend fun getRequest(requestId: String): PairingRequest? {
        require(requestId.isNotBlank())
        return requests.document(requestId).get().await().toObject(PairingRequest::class.java)
    }
}

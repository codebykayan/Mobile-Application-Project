package com.example.tinysteps_1.data.repository

import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.firestore
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class DeviceConnectionRepository {
    private val db = Firebase.firestore
    private val auth = Firebase.auth

    private fun approvedDevices(childId: String) = db.collection("pairingRequests")
        .whereEqualTo("parentId", auth.currentUser?.uid ?: error("Parent must sign in"))
        .whereEqualTo("childId", childId)
        .whereEqualTo("status", "approved")

    fun observeLinkedDevices(childId: String): Flow<Boolean> {
        check(auth.currentUser?.isAnonymous == false)
        return approvedDevices(childId).snapshots(MetadataChanges.INCLUDE)
            .filter { !it.metadata.isFromCache && !it.metadata.hasPendingWrites() }
            .map { !it.isEmpty }
    }

    suspend fun unlinkDevices(childId: String) {
        val parent = auth.currentUser ?: error("Parent must sign in")
        check(!parent.isAnonymous)
        val child = db.collection("children").document(childId).get(Source.SERVER).await()
        check(child.exists() && child.getString("parentId") == parent.uid)
        val devices = approvedDevices(childId).get(Source.SERVER).await().documents
        require(devices.size <= 500)
        if (devices.isEmpty()) return
        val batch = db.batch()
        devices.forEach { batch.update(it.reference, "status", "revoked") }
        batch.commit().await()
    }
}

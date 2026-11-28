
package com.example.tinysteps_1.data.repository

import com.example.tinysteps_1.data.model.Parent
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.tasks.await

class AuthRepository {

    private val auth = Firebase.auth
    private val parentRepository = ParentRepository()

    // Get the current Firebase user ID
    val currentUserId: String?
        get() = auth.currentUser?.uid

    // Check whether the current user is anonymous
    val isAnonymous: Boolean
        get() = auth.currentUser?.isAnonymous == true

    // Create or reuse an anonymous session for a child
    suspend fun signInAnonymously(): String {
        val existingUser = auth.currentUser

        if (existingUser != null) {
            check(existingUser.isAnonymous) {
                "A parent is currently signed in. Sign out before starting a child session."
            }
            return existingUser.uid
        }

        val result = auth.signInAnonymously().await()

        return result.user?.uid
            ?: throw IllegalStateException(
                "Anonymous sign in failed"
            )
    }

    // Create an account in Firebase Authentication
    suspend fun signUp(
        email: String,
        password: String
    ): String {
        val result = auth
            .createUserWithEmailAndPassword(
                email.trim(),
                password
            )
            .await()

        return result.user?.uid
            ?: throw IllegalStateException(
                "Account creation failed"
            )
    }

    // Register a parent and save their profile
    suspend fun registerParent(
        name: String,
        email: String,
        password: String
    ): String {
        require(name.isNotBlank())
        require(email.isNotBlank())
        require(password.length >= 6)

        val uid = signUp(email, password)

        val parent = Parent(
            parentId = uid,
            name = name.trim(),
            email = email.trim(),
            language = "en"
        )

        try {
            parentRepository.createParent(parent)
        } catch (e: Exception) {
            // Keep the Auth account if saving the profile fails.
            throw IllegalStateException(
                "Account created, but profile could not be saved. Please retry.",
                e
            )
        }

        return uid
    }

    // Sign in with email and password
    suspend fun signIn(
        email: String,
        password: String
    ): String {
        val result = auth
            .signInWithEmailAndPassword(
                email.trim(),
                password
            )
            .await()

        return result.user?.uid
            ?: throw IllegalStateException(
                "Sign in failed"
            )
    }

    // Sign out from Firebase
    fun signOut() {
        auth.signOut()
    }
}


package com.example.tinysteps_1.data.repository
import com.example.tinysteps_1.data.model.Parent
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.tasks.await
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.GoogleAuthProvider
import com.example.tinysteps_1.data.model.Teacher
import com.example.tinysteps_1.data.model.UserRole
import com.google.firebase.firestore.firestore
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
class AuthRepository {

    private val auth = Firebase.auth
    private val parentRepository = ParentRepository()
    private val teacherRepository = TeacherRepository()
    val currentUserId: String?
        get() = auth.currentUser?.uid

    val isAnonymous: Boolean
        get() = auth.currentUser?.isAnonymous == true
    fun observeCurrentUserId(): Flow<String?> = callbackFlow {
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            val user = firebaseAuth.currentUser

            trySend(
                if (user?.isAnonymous == false) user.uid
                else null
            )
        }

        auth.addAuthStateListener(listener)

        awaitClose {
            auth.removeAuthStateListener(listener)
        }
    }.distinctUntilChanged()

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

    suspend fun registerParent(
        name: String,
        email: String,
        password: String
    ): String {
        require(name.isNotBlank())
        require(email.isNotBlank())
        require(password.length >= 8) {
            "Password must be at least 8 characters"
        }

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

    // Register a teacher and save their profile
    suspend fun registerTeacher(
        name: String,
        email: String,
        password: String
    ): String {
        require(name.isNotBlank()) {
            "Teacher name is required"
        }

        require(email.isNotBlank()) {
            "Email is required"
        }

        require(password.length >= 8) {
            "Password must be at least 8 characters"
        }

        val uid = signUp(email, password)

        val teacher = Teacher(
            teacherId = uid,
            name = name.trim(),
            email = email.trim(),
            language = "en"
        )

        try {
            teacherRepository.createTeacher(teacher)
        } catch (e: Exception) {
            throw IllegalStateException(
                "Account created, but teacher profile could not be saved. Please retry.",
                e
            )
        }

        return uid
    }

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

    suspend fun signInWithGoogle(idToken: String): UserRole {
        check(auth.currentUser?.isAnonymous != true) {
            "Sign out of the child session first."
        }
        val credential = GoogleAuthProvider.getCredential(idToken, null)
        val user = auth.signInWithCredential(credential).await().user
            ?: error("Google sign-in failed")
        try {
            val db = Firebase.firestore
            val parentRef = db.collection("parents").document(user.uid)
            val teacherRef = db.collection("teachers").document(user.uid)
            return db.runTransaction { tx ->
                val parent = tx.get(parentRef)
                val teacher = tx.get(teacherRef)
                check(!(parent.exists() && teacher.exists())) { "Account has conflicting roles" }
                when {
                    parent.exists() -> UserRole.PARENT
                    teacher.exists() -> UserRole.TEACHER
                    else -> {
                        val email = user.email ?: error("Google account has no email")
                        check(user.isEmailVerified) { "Google email is not verified" }
                        tx.set(parentRef, Parent(
                            parentId = user.uid,
                            name = user.displayName?.takeIf { it.isNotBlank() }
                                ?: email.substringBefore("@"),
                            email = email
                        ))
                        UserRole.PARENT
                    }
                }
            }.await()
        } catch (e: Exception) {
            if (auth.currentUser?.uid == user.uid) auth.signOut()
            throw e
        }
    }

    suspend fun changePassword(
        currentPassword: String,
        newPassword: String
    ) {
        val user = auth.currentUser
            ?: throw IllegalStateException("No user is signed in")

        require(!user.isAnonymous) {
            "Anonymous users cannot change their password here"
        }

        check(user.providerData.any { it.providerId == EmailAuthProvider.PROVIDER_ID }) {
            "This account uses Google. Manage its password in your Google account."
        }

        val email = user.email
            ?: throw IllegalStateException("No email linked to this account")

        require(currentPassword.isNotBlank()) {
            "Current password is required"
        }

        require(newPassword.length >= 8) {
            "New password must be at least 8 characters"
        }

        require(newPassword.any { it.isDigit() }) {
            "New password must contain at least one number"
        }

        require(newPassword != currentPassword) {
            "New password must be different from current password"
        }

        val credential = EmailAuthProvider.getCredential(
            email,
            currentPassword
        )

        user.reauthenticate(credential).await()

        user.updatePassword(newPassword).await()
    }



    suspend fun getCurrentUserRole(): UserRole {
        val user = auth.currentUser
            ?: throw IllegalStateException("No user is signed in")

        if (user.isAnonymous) {
            return UserRole.CHILD
        }

        val db = Firebase.firestore
        val uid = user.uid

        val parentExists = db.collection("parents")
            .document(uid)
            .get()
            .await()
            .exists()

        val teacherExists = db.collection("teachers")
            .document(uid)
            .get()
            .await()
            .exists()

        check(!(parentExists && teacherExists)) {
            "Account has conflicting roles"
        }

        return when {
            parentExists -> UserRole.PARENT
            teacherExists -> UserRole.TEACHER
            else -> UserRole.INCOMPLETE
        }
    }

    suspend fun resetPassword(email: String) {
        val trimmedEmail = email.trim()

        require(trimmedEmail.isNotBlank()) {
            "Email is required"
        }

        auth.sendPasswordResetEmail(trimmedEmail).await()
    }

    fun signOut() {
        auth.signOut()
    }
}

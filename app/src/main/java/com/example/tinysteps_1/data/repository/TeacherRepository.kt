package com.example.tinysteps_1.data.repository

import com.example.tinysteps_1.data.model.Teacher
import com.google.firebase.Firebase
import com.google.firebase.firestore.firestore
import com.google.firebase.firestore.snapshots
import com.google.firebase.firestore.toObject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class TeacherRepository {

    private val teachers = Firebase.firestore.collection("teachers")

    fun getTeacher(uid: String): Flow<Teacher?> {
        return teachers.document(uid)
            .snapshots()
            .map { snapshot -> snapshot.toObject<Teacher>() }
    }

    suspend fun createTeacher(teacher: Teacher) {
        require(teacher.teacherId.isNotBlank()) {
            "Teacher ID is required"
        }

        teachers.document(teacher.teacherId)
            .set(teacher)
            .await()
    }

    suspend fun updateTeacher(
        uid: String,
        name: String
    ) {
        require(uid.isNotBlank()) {
            "Teacher ID is required"
        }

        val updatedName = name.trim()

        require(updatedName.isNotBlank()) {
            "Teacher name cannot be empty"
        }

        teachers.document(uid)
            .update("name", updatedName)
            .await()
    }

    suspend fun updateLanguage(
        uid: String,
        language: String
    ) {
        require(uid.isNotBlank())
        require(language == "en" || language == "ar")

        teachers.document(uid)
            .update("language", language)
            .await()
    }
    suspend fun updateNotifications(
        uid: String,
        enabled: Boolean
    ) {
        require(uid.isNotBlank()) {
            "Parent ID is required"
        }

        teachers.document(uid)
            .update("notificationsEnabled", enabled)
            .await()
    }
}

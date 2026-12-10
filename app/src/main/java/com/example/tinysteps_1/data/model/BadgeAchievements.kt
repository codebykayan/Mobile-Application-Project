package com.example.tinysteps_1.data.model

import java.util.Calendar
import java.util.TimeZone

object BadgeAchievements {
    val timeZone: TimeZone get() = TimeZone.getTimeZone("Asia/Riyadh")

    enum class Badge(val key: String, val label: String) {
        FIRST_TASK("firstTask", "First task"),
        FOUR_DAYS("fourDays", "4 days"),
        EARLY_BIRD("earlyBird", "Early bird"),
        TEN_TASKS("tenTasks", "10 tasks")
    }

    fun earned(assignments: List<TaskAssignment>): Set<Badge> {
        val completed = assignments.filter { it.status == "COMPLETED" }
            .distinctBy { it.assignmentId }
        val times = completed.mapNotNull { it.completedAt?.toDate()?.time }
        val days = times.map { time ->
            Calendar.getInstance(timeZone).apply {
                timeInMillis = time
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
        }.distinct().sorted()
        var streak = 0
        var longest = 0
        var previous: Long? = null
        for (day in days) {
            val next = previous?.let { value ->
                Calendar.getInstance(timeZone).apply {
                    timeInMillis = value
                    add(Calendar.DAY_OF_YEAR, 1)
                }.timeInMillis
            }
            streak = if (next == day) streak + 1 else 1
            longest = maxOf(longest, streak)
            previous = day
        }
        return buildSet {
            if (completed.isNotEmpty()) add(Badge.FIRST_TASK)
            if (completed.size >= 10) add(Badge.TEN_TASKS)
            if (longest >= 4) add(Badge.FOUR_DAYS)
            if (times.any { time ->
                    Calendar.getInstance(timeZone).apply { timeInMillis = time }
                        .get(Calendar.HOUR_OF_DAY) in 5..8
                }) add(Badge.EARLY_BIRD)
        }
    }
}

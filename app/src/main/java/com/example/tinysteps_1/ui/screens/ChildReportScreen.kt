package com.example.tinysteps_1.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.tinysteps_1.R
import com.example.tinysteps_1.ui.theme.TinyStepsTheme
import androidx.lifecycle.viewModelScope
import com.example.tinysteps_1.data.repository.ChildRepository
import com.example.tinysteps_1.data.repository.TaskRepository
import com.example.tinysteps_1.data.repository.TaskAssignmentRepository
import com.example.tinysteps_1.data.repository.TaskStepRepository
import com.example.tinysteps_1.data.repository.StepProgressRepository
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Job
import java.util.Calendar
import java.text.SimpleDateFormat
import java.util.Locale

enum class ReportPeriod {
    WEEK,
    MONTH
}

data class DailyTaskCountUi(
    val dayLabel: String,
    val count: Int,
    val maxCount: Int = 5
)

data class RecentTaskUi(
    val id: String,
    val title: String,
    val subtitle: String,
    val isCompleted: Boolean = false,
    val rewardStars: Int? = null,
    val iconEmoji: String = "🎒"
)

data class ChildReportUiState(
    val childId: String = "",
    val name: String = "Sara",
    val age: Int = 8,
    val avatar: String = "🐰",
    val tasksCompleted: Int = 0,
    val tasksNotCompleted: Int = 0,
    val completionRate: Int = 0,
    val starsEarned: Int = 45,
    val dayStreak: Int = 4,
    val selectedPeriod: ReportPeriod = ReportPeriod.WEEK,
    val periodLabel: String = "1–7 Oct",
    val chartData: List<DailyTaskCountUi> = emptyList(),
    val recentTasks: List<RecentTaskUi> = emptyList(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val avatarColor: Long = 0xFFDBEAFEL
)

class ChildReportViewModel : ViewModel() {

    private val childRepository = ChildRepository()
    private val taskRepository = TaskRepository()
    private val assignmentRepository = TaskAssignmentRepository()
    private val stepRepository = TaskStepRepository()
    private val progressRepository = StepProgressRepository()

    private var reportJob: Job? = null

    var uiState by mutableStateOf(
        ChildReportUiState(
            name = "",
            age = 0,
            avatar = "👤",
            tasksCompleted = 0,
            starsEarned = 0,
            dayStreak = 0,
            periodLabel = "",
            isLoading = true
        )
    )
        private set

    fun initialize(childId: String) {
        loadReport(childId, ReportPeriod.WEEK)
    }

    fun onPeriodSelected(period: ReportPeriod) {
        loadReport(uiState.childId, period)
    }

    private fun loadReport(
        childId: String,
        period: ReportPeriod
    ) {
        reportJob?.cancel()

        uiState = uiState.copy(
            childId = childId,
            selectedPeriod = period,
            isLoading = true,
            errorMessage = null
        )

        reportJob = viewModelScope.launch {
            try {
                val child = childRepository.getChild(childId)
                    ?: error("Child not found")

                val assignments =
                    assignmentRepository.getForChild(childId).first()

                val now = Calendar.getInstance()

                val start = (now.clone() as Calendar).apply {
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)

                    if (period == ReportPeriod.WEEK) {
                        add(Calendar.DAY_OF_YEAR, -6)
                    } else {
                        set(Calendar.DAY_OF_MONTH, 1)
                    }
                }

                val startMillis = start.timeInMillis
                val endMillis = now.timeInMillis

                val recentTasks = mutableListOf<RecentTaskUi>()
                val completionDates = mutableListOf<Long>()

                var tasksCompleted = 0
                var starsEarned = 0

                for (assignment in assignments) {
                    val task = taskRepository.getTask(
                        assignment.taskId
                    ) ?: continue

                    if (task.archived) continue

                    val completed =
                        assignment.status == "COMPLETED"

                    val completedTime =
                        assignment.completedAt?.toDate()?.time

                    val assignedTime =
                        assignment.assignedAt?.toDate()?.time

                    if (completed && completedTime != null) {
                        completionDates.add(completedTime)
                    }

                    val relevantTime = if (completed) {
                        completedTime
                    } else {
                        assignedTime
                    }

                    if (relevantTime == null ||
                        relevantTime !in startMillis..endMillis
                    ) continue

                    val steps = stepRepository
                        .getSteps(task.taskId).first()

                    val completedIds = progressRepository
                        .getProgress(assignment.assignmentId)
                        .first()
                        .filter { it.completed }
                        .map { it.stepId }
                        .toSet()

                    val completedSteps = steps.count {
                        it.stepId in completedIds
                    }

                    if (completed) {
                        tasksCompleted++
                        starsEarned += task.starsOnCompletion
                    }

                    recentTasks.add(
                        RecentTaskUi(
                            id = task.taskId,
                            title = task.title,
                            subtitle = if (completed) {
                                "Completed"
                            } else {
                                "$completedSteps of ${steps.size} steps"
                            },
                            isCompleted = completed,
                            rewardStars = if (completed) {
                                task.starsOnCompletion
                            } else null,
                            iconEmoji = "📋"
                        )
                    )
                }

                val dateFormat =
                    SimpleDateFormat("yyyy-MM-dd", Locale.US)

                val completedDays = completionDates.map {
                    dateFormat.format(java.util.Date(it))
                }.toSet()

                var streak = 0
                val streakDay = Calendar.getInstance()

                if (dateFormat.format(streakDay.time)
                    !in completedDays
                ) {
                    streakDay.add(Calendar.DAY_OF_YEAR, -1)
                }

                while (
                    dateFormat.format(streakDay.time)
                    in completedDays
                ) {
                    streak++
                    streakDay.add(Calendar.DAY_OF_YEAR, -1)
                }

                val rawChart = mutableListOf<DailyTaskCountUi>()

                if (period == ReportPeriod.WEEK) {
                    val dayFormat =
                        SimpleDateFormat("EEE", Locale.US)

                    for (i in 0..6) {
                        val day = (start.clone() as Calendar).apply {
                            add(Calendar.DAY_OF_YEAR, i)
                        }

                        val nextDay = (day.clone() as Calendar).apply {
                            add(Calendar.DAY_OF_YEAR, 1)
                        }

                        val count = completionDates.count {
                            it >= day.timeInMillis &&
                                    it < nextDay.timeInMillis
                        }

                        rawChart.add(
                            DailyTaskCountUi(
                                dayLabel = dayFormat.format(day.time),
                                count = count
                            )
                        )
                    }
                } else {
                    val daysInMonth =
                        start.getActualMaximum(Calendar.DAY_OF_MONTH)

                    val numberOfWeeks = (daysInMonth + 6) / 7

                    for (i in 0 until numberOfWeeks) {
                        val weekStart =
                            (start.clone() as Calendar).apply {
                                add(Calendar.DAY_OF_YEAR, i * 7)
                            }

                        val weekEnd =
                            (start.clone() as Calendar).apply {
                                add(
                                    Calendar.DAY_OF_YEAR,
                                    minOf((i + 1) * 7, daysInMonth)
                                )
                            }

                        val count = completionDates.count {
                            it >= weekStart.timeInMillis &&
                                    it < weekEnd.timeInMillis &&
                                    it <= endMillis
                        }

                        rawChart.add(
                            DailyTaskCountUi(
                                dayLabel = "W${i + 1}",
                                count = count
                            )
                        )
                    }
                }

                val maxCount = rawChart
                    .maxOfOrNull { it.count }
                    ?.coerceAtLeast(1) ?: 1

                val chartData = rawChart.map {
                    it.copy(maxCount = maxCount)
                }

                val periodLabel = if (period == ReportPeriod.WEEK) {
                    val format =
                        SimpleDateFormat("d MMM", Locale.US)

                    "${format.format(start.time)} – ${format.format(now.time)}"
                } else {
                    SimpleDateFormat(
                        "MMMM yyyy",
                        Locale.US
                    ).format(now.time)
                }

                uiState = uiState.copy(
                    childId = child.childId,
                    name = child.name,
                    age = child.age,
                    avatar = when (child.buddyId) {
                        "b1" -> "🐰"
                        "b2" -> "🐻"
                        "b3" -> "🐱"
                        "b4" -> "🦊"
                        "b5" -> "🐼"
                        "b6" -> "🐸"
                        "b7" -> "🦉"
                        "b8" -> "🦁"
                        "b9" -> "🦕"
                        else -> "👤"
                    },
                    avatarColor = child.avatarColor,
                    tasksCompleted = tasksCompleted,
                    tasksNotCompleted = recentTasks.count { !it.isCompleted },
                    completionRate = if (recentTasks.isNotEmpty()) {
                        (tasksCompleted * 100) / recentTasks.size
                    } else {
                        0
                    },
                    starsEarned = starsEarned,
                    dayStreak = streak,
                    selectedPeriod = period,
                    periodLabel = periodLabel,
                    chartData = chartData,
                    recentTasks = recentTasks,
                    isLoading = false,
                    errorMessage = null
                )

            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                uiState = uiState.copy(
                    isLoading = false,
                    errorMessage = e.message
                        ?: "Unable to load child report"
                )
            }
        }
    }
}

@Composable
fun ChildReportRoute(
    childId: String,
    onTaskClick: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ChildReportViewModel = viewModel()
) {
    LaunchedEffect(childId) {
        viewModel.initialize(childId)
    }

    ChildReportScreen(
        uiState = viewModel.uiState,
        onPeriodSelected = viewModel::onPeriodSelected,
        onTaskClick = onTaskClick,
        onBack = onBack,
        modifier = modifier
    )
}

@Composable
fun ChildReportScreen(
    uiState: ChildReportUiState,
    onPeriodSelected: (ReportPeriod) -> Unit,
    onTaskClick: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFFF8FAFC))
    ) {
        if (uiState.isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = MaterialTheme.colorScheme.primary
            )
        } else if (uiState.errorMessage != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = stringResource(R.string.final_report_error),
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(16.dp))

                androidx.compose.material3.TextButton(
                    onClick = onBack
                ) {
                    Text(stringResource(R.string.final_go_back))
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item {
                    Spacer(modifier = Modifier.height(16.dp))

                    // Top Bar: Back Arrow & Child Progress Title
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(id = R.string.back_content_description),
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = stringResource(id = R.string.child_progress_title, uiState.name),
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    // Profile Row: Avatar + Name/Age + Week/Month Chips
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val avatarBgColor = Color(uiState.avatarColor)

                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .background(avatarBgColor),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(text = uiState.avatar, fontSize = 28.sp)
                            }

                            Spacer(modifier = Modifier.width(14.dp))

                            Column {
                                Text(
                                    text = uiState.name,
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontSize = 20.sp,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = stringResource(R.string.final_child_age, uiState.age),
                                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        // Period Selector Chips (Week / Month)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ReportPeriodChip(
                                label = stringResource(id = R.string.period_week),
                                selected = uiState.selectedPeriod == ReportPeriod.WEEK,
                                onClick = { onPeriodSelected(ReportPeriod.WEEK) }
                            )
                            ReportPeriodChip(
                                label = stringResource(id = R.string.period_month),
                                selected = uiState.selectedPeriod == ReportPeriod.MONTH,
                                onClick = { onPeriodSelected(ReportPeriod.MONTH) }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    // Three Summary Cards Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ReportSummaryCard(
                            valueText = uiState.tasksCompleted.toString(),
                            label = stringResource(id = R.string.label_tasks_done),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                        ReportSummaryCard(
                            valueText = uiState.starsEarned.toString(),
                            label = stringResource(id = R.string.label_stars_earned),
                            iconEmoji = "⭐",
                            color = Color(0xFFD97706),
                            modifier = Modifier.weight(1f)
                        )
                        ReportSummaryCard(
                            valueText = uiState.dayStreak.toString(),
                            label = stringResource(id = R.string.label_day_streak),
                            iconEmoji = "🔥",
                            color = Color(0xFFEA580C),
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Spacer(modifier = Modifier.height(20.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ReportSummaryCard(
                            valueText = uiState.tasksNotCompleted.toString(),
                            label = stringResource(R.string.final_incomplete_tasks),
                            color = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.weight(1f)
                        )

                        ReportSummaryCard(
                            valueText = "${uiState.completionRate}%",
                            label = stringResource(R.string.final_completion_rate),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Spacer(modifier = Modifier.height(20.dp))
                    // Tasks per Day Bar Chart Card
                    TasksPerDayChart(
                        periodLabel = uiState.periodLabel,
                        chartData = uiState.chartData
                    )

                    Spacer(modifier = Modifier.height(24.dp))

                    // Recent Tasks Section Title
                    Text(
                        text = stringResource(id = R.string.section_recent_tasks),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Spacer(modifier = Modifier.height(8.dp))
                }

                // Recent Tasks Cards
                if (uiState.recentTasks.isEmpty()) {
                    item {
                        Text(
                            text = "No recent tasks available.",
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 16.dp)
                        )
                    }
                } else {
                    items(uiState.recentTasks) { task ->
                        RecentTaskCard(
                            task = task,
                            onClick = { onTaskClick(task.id) }
                        )
                    }
                }

                item {
                    Spacer(modifier = Modifier.height(32.dp))
                }
            }
        }
    }
}

@Composable
fun ReportSummaryCard(
    valueText: String,
    label: String,
    iconEmoji: String? = null,
    color: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = valueText,
                    style = MaterialTheme.typography.headlineLarge.copy(
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = color
                )
                if (iconEmoji != null) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(text = iconEmoji, fontSize = 16.sp)
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun ReportPeriodChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) Color(0xFFE8F5EE) else Color.White)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else Color(0xFFCBD5E1),
                shape = RoundedCornerShape(20.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 14.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            ),
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
fun TasksPerDayChart(
    periodLabel: String,
    chartData: List<DailyTaskCountUi>,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
        ) {
            // Chart Header: Tasks per day & Date range
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(id = R.string.chart_title_tasks_per_day),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )

                Text(
                    text = periodLabel,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Bar Chart Container
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                chartData.forEach { item ->
                    val progressRatio = if (item.maxCount > 0) {
                        (item.count.toFloat() / item.maxCount).coerceIn(0f, 1f)
                    } else 0f

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f)
                    ) {
                        // Vertical Bar Container
                        Box(
                            modifier = Modifier
                                .width(22.dp)
                                .height(125.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFFF1F5F9)),
                            contentAlignment = Alignment.BottomCenter
                        ) {
                            if (progressRatio > 0f) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .fillMaxHeight(progressRatio)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(MaterialTheme.colorScheme.primary)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        // Day Label below Bar
                        Text(
                            text = item.dayLabel,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun RecentTaskCard(
    task: RecentTaskUi,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Task Icon Container
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        if (task.isCompleted) Color(0xFFF1FAF4) else Color(0xFFFEF2F2)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(text = task.iconEmoji, fontSize = 24.sp)
            }

            Spacer(modifier = Modifier.width(14.dp))

            // Title & Subtitle
            Column(
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = task.title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = task.subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 14.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Right Badge ("In progress" or "+10 ★")
            if (!task.isCompleted) {
                Text(
                    text = stringResource(id = R.string.status_in_progress),
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFEDE9FE))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
            } else if (task.rewardStars != null) {
                Text(
                    text = stringResource(id = R.string.reward_stars_format, task.rewardStars),
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = Color(0xFFD97706),
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFFEF3C7))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ChildReportWeekPreview() {
    TinyStepsTheme {
        ChildReportScreen(
            uiState = ChildReportUiState(
                name = "Sara",
                age = 8,
                avatar = "🐰",
                tasksCompleted = 17,
                starsEarned = 45,
                dayStreak = 4,
                selectedPeriod = ReportPeriod.WEEK,
                periodLabel = "1–7 Oct",
                chartData = listOf(
                    DailyTaskCountUi("S", 4),
                    DailyTaskCountUi("M", 5),
                    DailyTaskCountUi("T", 3),
                    DailyTaskCountUi("W", 5),
                    DailyTaskCountUi("T", 4),
                    DailyTaskCountUi("F", 1),
                    DailyTaskCountUi("S", 0)
                ),
                recentTasks = listOf(
                    RecentTaskUi("t1", "Get Ready for School", "5 of 6 steps · today", false, iconEmoji = "🎒"),
                    RecentTaskUi("t2", "Water the Plants", "Yesterday", true, 10, iconEmoji = "🌱")
                )
            ),
            onPeriodSelected = {},
            onTaskClick = {},
            onBack = {}
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun ChildReportMonthPreview() {
    TinyStepsTheme {
        ChildReportScreen(
            uiState = ChildReportUiState(
                name = "Sara",
                age = 8,
                avatar = "🐰",
                tasksCompleted = 48,
                starsEarned = 180,
                dayStreak = 12,
                selectedPeriod = ReportPeriod.MONTH,
                periodLabel = "October 2026",
                chartData = listOf(
                    DailyTaskCountUi("W1", 12, 15),
                    DailyTaskCountUi("W2", 15, 15),
                    DailyTaskCountUi("W3", 10, 15),
                    DailyTaskCountUi("W4", 8, 15)
                )
            ),
            onPeriodSelected = {},
            onTaskClick = {},
            onBack = {}
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun ChildReportEmptyPreview() {
    TinyStepsTheme {
        ChildReportScreen(
            uiState = ChildReportUiState(
                name = "Omar",
                age = 10,
                avatar = "🐻",
                tasksCompleted = 0,
                starsEarned = 0,
                dayStreak = 0,
                chartData = emptyList(),
                recentTasks = emptyList()
            ),
            onPeriodSelected = {},
            onTaskClick = {},
            onBack = {}
        )
    }
}

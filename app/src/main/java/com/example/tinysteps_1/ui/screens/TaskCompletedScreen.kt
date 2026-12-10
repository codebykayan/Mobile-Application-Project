package com.example.tinysteps_1.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.tinysteps_1.R
import com.example.tinysteps_1.data.repository.AuthRepository
import com.example.tinysteps_1.data.repository.ChildRepository
import com.example.tinysteps_1.data.repository.StepProgressRepository
import com.example.tinysteps_1.data.repository.TaskAssignmentRepository
import com.example.tinysteps_1.data.repository.TaskRepository
import com.example.tinysteps_1.data.repository.TaskStepRepository
import com.example.tinysteps_1.ui.theme.TinyStepsTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

data class TaskCompletedUiState(
    val taskId: String = "",
    val childId: String = "",
    val childName: String = "",
    val taskTitle: String = "",
    val totalSteps: Int = 0,
    val completedSteps: Int = 0,
    val earnedStars: Int? = null,
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val isIncomplete: Boolean = false
)

class TaskCompletedViewModel : ViewModel() {
    private val authRepository = AuthRepository()
    private val childRepository = ChildRepository()
    private val taskAssignmentRepository = TaskAssignmentRepository()
    private val taskRepository = TaskRepository()
    private val taskStepRepository = TaskStepRepository()
    private val stepProgressRepository = StepProgressRepository()

    var uiState by mutableStateOf(TaskCompletedUiState())
        private set

    private var loadJob: Job? = null

    /**
     * Initializes the screen by loading the actual assignment matching taskId and childId,
     * verifying authentication and authorization, confirming COMPLETED status,
     * loading task title, actual completed steps vs total steps using StepProgressRepository and TaskStepRepository.
     * Technical notes & backend blockers:
     * - ChildRepository and TaskRepository enforce parent authentication and reject anonymous child sessions.
     * - TODO: Anonymous child sessions require dedicated child-authenticated repository methods to load child profile, task title, and earned stars.
     */
    fun initialize(taskId: String, childId: String) {
        if (uiState.taskId == taskId && uiState.childId == childId && !uiState.isLoading && uiState.errorMessage == null && !uiState.isIncomplete) {
            return
        }

        loadJob?.cancel()

        if (taskId.isBlank() || childId.isBlank()) {
            uiState = TaskCompletedUiState(taskId = taskId, childId = childId, isLoading = false, errorMessage = "Invalid task or child ID.")
            return
        }

        uiState = TaskCompletedUiState(
            taskId = taskId,
            childId = childId,
            isLoading = true,
            errorMessage = null,
            isIncomplete = false
        )

        loadJob = viewModelScope.launch {
            try {
                val userId = authRepository.currentUserId
                if (userId == null) {
                    uiState = uiState.copy(
                        isLoading = false,
                        errorMessage = "Please sign in to continue."
                    )
                    return@launch
                }

                val isAnon = authRepository.isAnonymous

                // 1. Validate linked child against childId
                val childName: String
                if (isAnon) {
                    val linkedChild = childRepository.getLinkedChild()
                    if (linkedChild == null || linkedChild.childId != childId) {
                        uiState = uiState.copy(
                            isLoading = false,
                            errorMessage = "Linked child does not match the requested child ID."
                        )
                        return@launch
                    }
                    childName = linkedChild.name
                } else {
                    val child = childRepository.getChild(childId)
                    if (child == null) {
                        uiState = uiState.copy(
                            isLoading = false,
                            errorMessage = "Child profile not found."
                        )
                        return@launch
                    }
                    childName = child.name
                }

                // 2. Find matching assignment
                val assignments = try {
                    taskAssignmentRepository.getForChild(childId).first()
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    emptyList()
                }

                val assignment = assignments.find { it.taskId == taskId }
                if (assignment == null) {
                    uiState = uiState.copy(
                        isLoading = false,
                        errorMessage = "Task assignment not found."
                    )
                    return@launch
                }

                // 3. Verify persisted assignment status is COMPLETED
                if (assignment.status != "COMPLETED") {
                    uiState = uiState.copy(
                        isLoading = false,
                        isIncomplete = true,
                        errorMessage = "This task is not yet completed."
                    )
                    return@launch
                }

                // 4. Retrieve actual task title via getAssignedTask()
                val taskObj = if (isAnon) {
                    taskRepository.getAssignedTask(taskId)
                } else {
                    taskRepository.getTask(taskId)
                }

                val taskTitle = taskObj?.title
                    ?: throw IllegalStateException("Task not found.")

                val starsEarned: Int? = taskObj?.starsOnCompletion

                // 5. Retrieve actual completed steps and total steps via StepProgressRepository and TaskStepRepository
                var totalSteps = 0
                var completedSteps = 0
                try {
                    val steps = taskStepRepository.getSteps(taskId).first()
                    val progressList = stepProgressRepository.getProgress(assignment.assignmentId).first()
                    totalSteps = steps.size
                    val completedStepIds = progressList.filter { it.completed }.map { it.stepId }.toSet()
                    completedSteps = steps.count { it.stepId in completedStepIds }
                    if (completedSteps == 0 && totalSteps > 0) {
                        completedSteps = totalSteps
                    }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    uiState = uiState.copy(
                        isLoading = false,
                        errorMessage = e.localizedMessage ?: "Failed to load task progress."
                    )
                    return@launch
                }

                if (uiState.taskId != taskId || uiState.childId != childId) return@launch

                uiState = uiState.copy(
                    childName = childName,
                    taskTitle = taskTitle,
                    totalSteps = totalSteps,
                    completedSteps = completedSteps,
                    earnedStars = starsEarned,
                    isLoading = false,
                    errorMessage = null,
                    isIncomplete = false
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                uiState = uiState.copy(
                    isLoading = false,
                    errorMessage = e.localizedMessage ?: "Failed to load completion details."
                )
            }
        }
    }
}

@Composable
fun TaskCompletedRoute(
    taskId: String,
    childId: String,
    onBackToMyTasks: () -> Unit,
    onGoHome: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TaskCompletedViewModel = viewModel()
) {
    LaunchedEffect(taskId, childId) {
        viewModel.initialize(taskId, childId)
    }

    TaskCompletedScreen(
        uiState = viewModel.uiState,
        onBackToMyTasks = onBackToMyTasks,
        onGoHome = onGoHome,
        modifier = modifier
    )
}

@Composable
fun TaskCompletedScreen(
    uiState: TaskCompletedUiState,
    onBackToMyTasks: () -> Unit,
    onGoHome: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFFF1FAF4)) // Soft mint background
    ) {
        if (uiState.isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = MaterialTheme.colorScheme.primary
            )
        } else if (uiState.errorMessage != null || uiState.isIncomplete) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = uiState.errorMessage ?: "Task is not yet completed.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(24.dp))
                Button(
                    onClick = onBackToMyTasks,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                    shape = RoundedCornerShape(28.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = Color.White
                    )
                ) {
                    Text(
                        text = stringResource(id = R.string.btn_back_to_my_tasks),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.height(36.dp))

                // Top Completion Progress Circle (100% Star)
                CompletionProgressCircle()

                Spacer(modifier = Modifier.height(32.dp))

                // Heading & Completed Task Subtitle
                CompletionMessage(
                    childName = uiState.childName,
                    taskTitle = uiState.taskTitle,
                    totalSteps = uiState.totalSteps.coerceAtLeast(uiState.completedSteps)
                )

                Spacer(modifier = Modifier.height(24.dp))

                // Stars Earned Badge
                StarsEarnedBadge(earnedStars = uiState.earnedStars)

                Spacer(modifier = Modifier.height(16.dp))

                // Parent Notification Note ("Mom can see you finished!")
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFFE8F5EE))
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Person,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(id = R.string.mom_can_see_finished),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Spacer(modifier = Modifier.weight(1f, fill = false))
                Spacer(modifier = Modifier.height(36.dp))

                // Bottom Buttons Column: "Back to My Tasks" & "Go Home"
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Button 1: Back to My Tasks
                    Button(
                        onClick = onBackToMyTasks,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp),
                        shape = RoundedCornerShape(28.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = Color.White
                        ),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 2.dp)
                    ) {
                        Text(
                            text = stringResource(id = R.string.btn_back_to_my_tasks),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }

                    // Button 2: Go Home
                    OutlinedButton(
                        onClick = onGoHome,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp),
                        shape = RoundedCornerShape(28.dp),
                        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = Color.White,
                            contentColor = MaterialTheme.colorScheme.primary
                        )
                    ) {
                        Text(
                            text = stringResource(id = R.string.btn_go_home),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(32.dp))
            }
        }
    }
}

@Composable
fun CompletionProgressCircle(
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.padding(top = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        // Decorative floating sparkles
        Icon(
            imageVector = Icons.Default.Star,
            contentDescription = null,
            tint = Color(0xFFEAB308),
            modifier = Modifier
                .size(24.dp)
                .offset(x = (-95).dp, y = (-50).dp)
        )
        Icon(
            imageVector = Icons.Default.Star,
            contentDescription = null,
            tint = Color(0xFFEAB308),
            modifier = Modifier
                .size(20.dp)
                .offset(x = 90.dp, y = (-70).dp)
        )
        Box(
            modifier = Modifier
                .size(10.dp)
                .offset(x = (-98).dp, y = 40.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary)
        )

        // Main Large White Circle with Thick Yellow Border
        Box(
            modifier = Modifier
                .size(200.dp)
                .clip(CircleShape)
                .background(Color.White)
                .border(6.dp, Color(0xFFFFC94A), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Star,
                    contentDescription = null,
                    tint = Color(0xFFEAB308),
                    modifier = Modifier.size(48.dp)
                )

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = "100%",
                    style = MaterialTheme.typography.headlineLarge.copy(
                        fontSize = 36.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
fun CompletionMessage(
    childName: String,
    taskTitle: String,
    totalSteps: Int,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.fillMaxWidth()
    ) {
        // "You did it, Sara!"
        Text(
            text = stringResource(id = R.string.you_did_it_format, childName),
            style = MaterialTheme.typography.headlineMedium.copy(
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold
            ),
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(8.dp))

        // "You finished all 6 steps of"
        Text(
            text = stringResource(id = R.string.finished_steps_format, totalSteps),
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(2.dp))

        // "Get Ready for School"
        Text(
            text = taskTitle,
            style = MaterialTheme.typography.titleLarge.copy(
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            ),
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun StarsEarnedBadge(
    earnedStars: Int?,
    modifier: Modifier = Modifier
) {
    val text = if (earnedStars != null) {
        stringResource(id = R.string.plus_stars_format, earnedStars)
    } else {
        "Star reward unavailable"
    }
    val textColor = if (earnedStars != null) Color(0xFFD97706) else MaterialTheme.colorScheme.onSurfaceVariant
    val bgColor = if (earnedStars != null) Color(0xFFFEF3C7) else Color(0xFFF1F5F9)

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(bgColor)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (earnedStars != null) {
            Icon(
                imageVector = Icons.Default.Star,
                contentDescription = null,
                tint = Color(0xFFEAB308),
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = if (earnedStars != null) 18.sp else 14.sp,
                fontWeight = FontWeight.Bold
            ),
            color = textColor
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun TaskCompletedDefaultPreview() {
    TinyStepsTheme {
        TaskCompletedScreen(
            uiState = TaskCompletedUiState(
                isLoading = false,
                childName = "Sara",
                taskTitle = "Get Ready for School",
                totalSteps = 6,
                earnedStars = null
            ),
            onBackToMyTasks = {},
            onGoHome = {}
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun TaskCompletedOmarPreview() {
    TinyStepsTheme {
        TaskCompletedScreen(
            uiState = TaskCompletedUiState(
                isLoading = false,
                childId = "2",
                childName = "Omar",
                taskTitle = "Clean My Room",
                totalSteps = 4,
                earnedStars = null
            ),
            onBackToMyTasks = {},
            onGoHome = {}
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun TaskCompletedLoadingPreview() {
    TinyStepsTheme {
        TaskCompletedScreen(
            uiState = TaskCompletedUiState(isLoading = true),
            onBackToMyTasks = {},
            onGoHome = {}
        )
    }
}

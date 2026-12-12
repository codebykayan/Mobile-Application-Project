package com.example.tinysteps_1.ui.screens

import androidx.compose.foundation.background
import coil.compose.AsyncImage
import androidx.compose.foundation.Image
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.asImageBitmap
import com.example.tinysteps_1.data.model.StepImageCodec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

data class StepByStepTaskUiState(
    val taskId: String = "",
    val childId: String = "",
    val assignmentId: String = "",
    val taskTitle: String = "Task",
    val currentStepIndex: Int = 0,
    val steps: List<TaskStepUi> = emptyList(),
    val isLoading: Boolean = true,
    val isSubmitting: Boolean = false,
    val errorMessage: String? = null,
    val isCompleted: Boolean = false,
    val taskDescription: String = "",
    val taskStars: Int? = null
)

class StepByStepTaskViewModel : ViewModel() {
    private val authRepository = AuthRepository()
    private val childRepository = ChildRepository()
    private val taskAssignmentRepository = TaskAssignmentRepository()
    private val taskRepository = TaskRepository()
    private val taskStepRepository = TaskStepRepository()
    private val stepProgressRepository = StepProgressRepository()

    var uiState by mutableStateOf(StepByStepTaskUiState())
        private set

    private var loadJob: Job? = null

    /**
     * Initializes the screen by validating the linked child and assigned task using getAssignedTask(),
     * restoring the first incomplete step using persisted progress.
     */
    fun initialize(taskId: String, childId: String) {
        if (uiState.taskId == taskId && uiState.childId == childId && loadJob?.isActive == true && uiState.errorMessage == null) {
            return
        }

        loadJob?.cancel()

        if (taskId.isBlank() || childId.isBlank()) {
            uiState = StepByStepTaskUiState(taskId = taskId, childId = childId, isLoading = false, errorMessage = "Invalid task or child ID.")
            return
        }

        uiState = StepByStepTaskUiState(
            taskId = taskId,
            childId = childId,
            isLoading = true,
            errorMessage = null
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

                // Validate linked child against childId
                if (isAnon) {
                    val linkedChild = childRepository.getLinkedChild()
                    if (linkedChild == null || linkedChild.childId != childId) {
                        uiState = uiState.copy(
                            isLoading = false,
                            errorMessage = "Linked child does not match the requested child ID."
                        )
                        return@launch
                    }
                } else {
                    val child = childRepository.getChild(childId)
                    if (child == null) {
                        uiState = uiState.copy(
                            isLoading = false,
                            errorMessage = "Child profile not found."
                        )
                        return@launch
                    }
                }

                val assignments = taskAssignmentRepository.getForChild(childId).first()
                val assignment = assignments.find { it.taskId == taskId }
                if (assignment == null) {
                    uiState = uiState.copy(
                        isLoading = false,
                        errorMessage = "Task assignment not found for this child."
                    )
                    return@launch
                }

                val assignmentId = assignment.assignmentId

                val taskObj = if (isAnon) {
                    taskRepository.getAssignedTask(taskId)
                } else {
                    taskRepository.getTask(taskId)
                } ?: error("Task not found.")

                val taskTitle = taskObj.title

                try {
                    combine(
                        taskStepRepository.getSteps(taskId),
                        stepProgressRepository.getProgress(assignmentId),
                        taskAssignmentRepository.getForChild(childId)
                    ) { steps, progressList, currentAssignments ->
                        Triple(steps, progressList, currentAssignments.firstOrNull { it.assignmentId == assignmentId })
                    }.collect { (steps, progressList, currentAssignment) ->
                        check(currentAssignment != null) { "Task assignment no longer exists." }
                        val completedStepIds = progressList.filter { it.completed }.map { it.stepId }.toSet()

                        val stepsUi = steps.mapIndexed { index, step ->
                            TaskStepUi(
                                id = step.stepId,
                                instruction = step.instruction,
                                stepNumber = index + 1,
                                imageUri = step.imageUri,
                                isCompleted = step.stepId in completedStepIds,
                                hint = step.detail
                            )
                        }

                        // Restore the first actual incomplete step
                        val firstIncompleteIndex = stepsUi.indexOfFirst { !it.isCompleted }
                        val currentIndex = if (firstIncompleteIndex == -1) {
                            if (stepsUi.isNotEmpty()) stepsUi.size - 1 else 0
                        } else {
                            firstIncompleteIndex
                        }

                        val isDone = currentAssignment.status == "COMPLETED"

                        uiState = uiState.copy(
                            assignmentId = assignmentId,
                            taskTitle = taskTitle,
                            taskDescription = taskObj.description.orEmpty(),
                            taskStars = taskObj.starsOnCompletion,
                            steps = stepsUi,
                            currentStepIndex = currentIndex,
                            isLoading = false,
                            errorMessage = null,
                            isCompleted = isDone
                        )
                    }
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    uiState = uiState.copy(
                        isLoading = false,
                        errorMessage = e.localizedMessage ?: "Failed to load task steps."
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                uiState = uiState.copy(
                    isLoading = false,
                    errorMessage = e.localizedMessage ?: "Failed to initialize task."
                )
            }
        }
    }

    /**
     * Saves completed steps using StepProgressRepository.markDone, preventing submission of already completed steps
     * and re-reading persisted progress after markDone. Advances to next actual incomplete step.
     * Verifies persisted COMPLETED assignment status before navigating to TaskCompleted.
     */
    fun completeCurrentStep(onFinished: () -> Unit) {
        if (uiState.isLoading || uiState.isSubmitting || uiState.isCompleted) return
        val currentStep = uiState.steps.getOrNull(uiState.currentStepIndex) ?: return
        if (currentStep.isCompleted) return
        val assignmentId = uiState.assignmentId

        if (assignmentId.isBlank()) {
            uiState = uiState.copy(errorMessage = "Assignment ID is missing.")
            return
        }

        uiState = uiState.copy(isSubmitting = true, errorMessage = null)

        viewModelScope.launch {
            try {
                // Save completed step using StepProgressRepository.markDone()
                stepProgressRepository.markDone(assignmentId, currentStep.id)

                // Re-read persisted step progress and assignment status after markDone()
                val progressList = stepProgressRepository.getProgress(assignmentId).first()
                val completedStepIds = progressList.filter { it.completed }.map { it.stepId }.toSet()

                val latestSteps = taskStepRepository.getSteps(uiState.taskId).first()
                val updatedSteps = latestSteps.mapIndexed { index, step ->
                    TaskStepUi(
                        id = step.stepId,
                        instruction = step.instruction,
                        stepNumber = index + 1,
                        imageUri = step.imageUri,
                        isCompleted = step.stepId in completedStepIds || step.stepId == currentStep.id,
                        hint = step.detail
                    )
                }

                // Find next actual incomplete step instead of simply currentStepIndex + 1
                val nextIncompleteIndex = updatedSteps.indexOfFirst { !it.isCompleted }

                if (nextIncompleteIndex != -1) {
                    uiState = uiState.copy(
                        steps = updatedSteps,
                        currentStepIndex = nextIncompleteIndex,
                        isSubmitting = false
                    )
                } else {
                    // Verify persisted assignment completion before navigating to TaskCompleted
                    val assignments = taskAssignmentRepository.getForChild(uiState.childId).first()
                    val assignment = assignments.find { it.assignmentId == assignmentId }
                    val isReallyCompleted = assignment?.status == "COMPLETED" && updatedSteps.all { it.isCompleted }
                    uiState = uiState.copy(
                        steps = updatedSteps,
                        isSubmitting = false,
                        isCompleted = isReallyCompleted
                    )

                    if (isReallyCompleted) {
                        onFinished()
                    } else {
                        uiState = uiState.copy(errorMessage = "Task completion pending verification.")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                uiState = uiState.copy(
                    isSubmitting = false,
                    errorMessage = e.localizedMessage ?: "Failed to save step progress."
                )
            }
        }
    }
    fun completeTaskWithoutSteps(onFinished: () -> Unit) {
        if (uiState.isLoading || uiState.isSubmitting || uiState.isCompleted) return
        if (uiState.steps.isNotEmpty()) return

        val assignmentId = uiState.assignmentId
        if (assignmentId.isBlank()) return

        uiState = uiState.copy(
            isSubmitting = true,
            errorMessage = null
        )

        viewModelScope.launch {
            try {
                stepProgressRepository.completeAssignment(assignmentId)

                uiState = uiState.copy(
                    isSubmitting = false,
                    isCompleted = true
                )

                onFinished()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                uiState = uiState.copy(
                    isSubmitting = false,
                    errorMessage = e.localizedMessage ?: "Failed to complete task."
                )
            }
        }
    }
    fun retry(taskId: String, childId: String) {
        initialize(taskId, childId)
    }
}

@Composable
fun StepByStepTaskRoute(
    taskId: String,
    childId: String,
    onTaskCompleted: (String, String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: StepByStepTaskViewModel = viewModel()
) {
    LaunchedEffect(taskId, childId) {
        viewModel.initialize(taskId, childId)
    }

    StepByStepTaskScreen(
        uiState = viewModel.uiState,
        onDone = {
            if (viewModel.uiState.steps.isEmpty()) {
                viewModel.completeTaskWithoutSteps {
                    onTaskCompleted(taskId, childId)
                }
            } else {
                viewModel.completeCurrentStep {
                    onTaskCompleted(taskId, childId)
                }
            }
        },
        onRetry = {
            viewModel.retry(taskId, childId)
        },
        onClose = onClose,
        modifier = modifier
    )
}

@Composable
fun StepByStepTaskScreen(
    uiState: StepByStepTaskUiState,
    onDone: () -> Unit,
    onRetry: () -> Unit = {},
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val currentStep = uiState.steps.getOrNull(uiState.currentStepIndex)
    val totalSteps = uiState.steps.size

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
        } else if (uiState.errorMessage != null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = uiState.errorMessage,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = onRetry) {
                        Text(text = "Retry")
                    }
                    Button(onClick = onClose) {
                        Text(text = "Close")
                    }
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
                Spacer(modifier = Modifier.height(16.dp))

                // Header Bar: Circular X Close Button & Task Title
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                            .clickable(onClick = onClose),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(id = R.string.back_content_description),
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(14.dp))

                    Text(
                        text = uiState.taskTitle,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))

                if (totalSteps > 0) {
                    // Segmented Progress Indicator Bar
                    StepProgressIndicator(
                        currentStepIndex = uiState.currentStepIndex,
                        totalSteps = totalSteps
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    // "Step X of Y" Badge
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFFE8F5EE))
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = stringResource(
                                id = R.string.step_progress_badge,
                                uiState.currentStepIndex + 1,
                                totalSteps
                            ),
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    Spacer(modifier = Modifier.height(24.dp))

                    // Large Step Image Card
                    if (currentStep != null) {
                        StepImageCard(step = currentStep)

                        Spacer(modifier = Modifier.height(28.dp))

                        // Step Instruction Title & Short Hint
                        StepInstruction(
                            title = currentStep.instruction,
                            hint = currentStep.hint
                        )
                    }

                } else {
                    Spacer(modifier = Modifier.height(24.dp))

                    Card(
                        shape = RoundedCornerShape(32.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFE8F5EE)),
                        modifier = Modifier.fillMaxWidth().height(280.dp)
                    ) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(text = "🎒", fontSize = 110.sp)
                        }
                    }

                    Spacer(modifier = Modifier.height(28.dp))

                    StepInstruction(
                        title = uiState.taskTitle,
                        hint = uiState.taskDescription
                    )

                    uiState.taskStars?.let { stars ->
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = "⭐ $stars",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Spacer(modifier = Modifier.weight(1f, fill = false))
                Spacer(modifier = Modifier.height(36.dp))

                // Large Green Done Button
                Button(
                    onClick = onDone,
                    enabled = !uiState.isSubmitting && !uiState.isCompleted &&
                            (totalSteps == 0 || currentStep?.isCompleted == false),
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
                    if (uiState.isSubmitting) {
                        CircularProgressIndicator(
                            color = Color.White,
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.5.dp
                        )
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (totalSteps == 0) "Complete Task" else stringResource(id = R.string.btn_done),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(32.dp))
            }
        }
    }
}

@Composable
fun StepProgressIndicator(
    currentStepIndex: Int,
    totalSteps: Int,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (i in 0 until totalSteps) {
            val segmentColor = when {
                i < currentStepIndex -> MaterialTheme.colorScheme.primary // Green completed
                i == currentStepIndex -> Color(0xFFFFC94A)               // Yellow active
                else -> Color(0xFFCBD5E1)                                 // Grey upcoming
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(segmentColor)
            )
        }
    }
}

@Composable
fun StepImageCard(
    step: TaskStepUi,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RoundedCornerShape(32.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFE8F0FE)), // Soft pastel blue
        elevation = CardDefaults.cardElevation(defaultElevation = 0.5.dp),
        modifier = modifier
            .fillMaxWidth()
            .height(280.dp)
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            val emoji = step.iconEmoji ?: "🎒"
            val bitmap by produceState<android.graphics.Bitmap?>(null, step.imageUri) {
                value = null
                value = null
                value = withContext(Dispatchers.IO) { StepImageCodec.decode(step.imageUri) }
            }
            val decoded = bitmap
            if (decoded != null) {
                Image(
                    bitmap = decoded.asImageBitmap(),
                    contentDescription = "Step photo",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit
                )
            } else if (step.imageUri?.startsWith("https://") == true) {
                AsyncImage(
                    model = step.imageUri,
                    contentDescription = "Step photo",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit
                )
            } else if (emoji == "🎒") {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    // Main Backpack 🎒 only for school prep tasks, or neutral placeholder for unrelated steps
                    Text(
                        text = "🎒",
                        fontSize = 110.sp,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
            } else {
                Text(
                    text = emoji,
                    fontSize = 120.sp
                )
            }
        }
    }
}

@Composable
fun StepInstruction(
    title: String,
    hint: String?,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.fillMaxWidth()
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium.copy(
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold
            ),
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )

        if (!hint.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = hint,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun StepByStepTaskFirstStepPreview() {
    val sampleSteps = listOf(
        TaskStepUi("s1", "Make your bed", stepNumber = 1, iconEmoji = "🛏️", isCompleted = false, hint = "Pull up sheets and arrange pillows"),
        TaskStepUi("s2", "Brush your teeth", stepNumber = 2, iconEmoji = "🪥", isCompleted = false, hint = "2 minutes with toothpaste"),
        TaskStepUi("s3", "Wash your face", stepNumber = 3, iconEmoji = "🧼", isCompleted = false, hint = "Use warm water")
    )
    TinyStepsTheme {
        StepByStepTaskScreen(
            uiState = StepByStepTaskUiState(
                isLoading = false,
                currentStepIndex = 0,
                steps = sampleSteps
            ),
            onDone = {},
            onClose = {}
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun StepByStepTaskInProgressPreview() {
    val sampleSteps = listOf(
        TaskStepUi("s1", "Make your bed", stepNumber = 1, iconEmoji = "🛏️", isCompleted = true, hint = "Pull up sheets"),
        TaskStepUi("s2", "Brush your teeth", stepNumber = 2, iconEmoji = "🪥", isCompleted = true, hint = "2 minutes with toothpaste"),
        TaskStepUi("s3", "Wash your face", stepNumber = 3, iconEmoji = "🧼", isCompleted = false, hint = "Use warm water")
    )
    TinyStepsTheme {
        StepByStepTaskScreen(
            uiState = StepByStepTaskUiState(
                isLoading = false,
                currentStepIndex = 2,
                steps = sampleSteps
            ),
            onDone = {},
            onClose = {}
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun StepByStepTaskFinalStepPreview() {
    val sampleSteps = listOf(
        TaskStepUi("s1", "Make your bed", stepNumber = 1, iconEmoji = "🛏️", isCompleted = true),
        TaskStepUi("s2", "Brush your teeth", stepNumber = 2, iconEmoji = "🪥", isCompleted = true),
        TaskStepUi("s3", "Wash your face", stepNumber = 3, iconEmoji = "🧼", isCompleted = true),
        TaskStepUi("s4", "Put on your clothes", stepNumber = 4, iconEmoji = "👕", isCompleted = true),
        TaskStepUi("s5", "Eat your breakfast", stepNumber = 5, iconEmoji = "🥣", isCompleted = true),
        TaskStepUi("s6", "Pack your school bag", stepNumber = 6, iconEmoji = "🎒", isCompleted = false, hint = "Books, pencil case and water bottle")
    )
    TinyStepsTheme {
        StepByStepTaskScreen(
            uiState = StepByStepTaskUiState(
                isLoading = false,
                currentStepIndex = 5,
                steps = sampleSteps
            ),
            onDone = {},
            onClose = {}
        )
    }
}

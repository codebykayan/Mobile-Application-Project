package com.example.tinysteps_1.navigation


import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.navigation.compose.currentBackStackEntryAsState
import kotlinx.coroutines.flow.collect
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import android.util.Log
import com.example.tinysteps_1.data.repository.AuthRepository
import com.example.tinysteps_1.data.model.UserRole
import com.example.tinysteps_1.data.repository.ChildRepository
import com.example.tinysteps_1.data.repository.PairingRequestRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import com.example.tinysteps_1.ui.screens.*
import com.example.tinysteps_1.ui.viewmodel.SettingsViewModel

object Routes {
    const val SPLASH = "splash"
    const val ROLE_SELECTION = "role_selection"
    const val PARENT_SIGNIN = "parent_signin"
    const val CHILD_ENTERCODE = "child_entercode"
    const val CREATE_ACCOUNT = "create_account"
    const val PARENT_HOME = "parent_home"
    const val TASK_DETAILS = "task_details/{taskId}?childId={childId}"
    const val CREATE_TASK = "create_task"
    const val EDIT_TASK = "edit_task/{taskId}"
    const val ADD_EDIT_STEP = "add_edit_step?taskId={taskId}&stepId={stepId}"
    const val NOTIFICATIONS = "notifications"
    const val CHILDREN_LIST = "children_list"
    const val CHILDREN_PROGRESS = "children_progress"
    const val CHILD_REPORT = "child_report/{childId}"
    const val ADD_EDIT_CHILD = "add_edit_child?childId={childId}"
    const val LINK_DEVICE = "link_device?childId={childId}"
    const val REWARDS_LIST = "rewards_list"
    const val ADD_EDIT_REWARD = "add_edit_reward?rewardId={rewardId}"
    const val REWARD_REQUESTS = "reward_requests"
    const val SETTINGS_LIST = "settings_list"
    const val PROFILE = "profile"
    const val CHANGE_PASSWORD = "change_password"
    const val CHOOSE_CHILD = "choose_child?mode={mode}"
    const val CHOOSE_BUDDY = "choose_buddy?childId={childId}"
    const val CHILD_HOME = "child_home?childId={childId}"
    const val STEP_BY_STEP_TASK = "step_by_step_task/{taskId}?childId={childId}"
    const val TASK_COMPLETED = "task_completed?taskId={taskId}&childId={childId}"
    const val CHILD_TASKS = "child_tasks?childId={childId}"
    const val CHILD_REWARDS = "child_rewards?childId={childId}"
    const val MY_REWARDS = "my_rewards?childId={childId}"
    const val CHILD_PROFILE = "child_profile?childId={childId}"
}

@Composable
fun AppNavigation(
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController()
) {
    val currentEntry by navController.currentBackStackEntryAsState()
    val childSessionActive = currentEntry?.destination?.route in setOf(
        Routes.CHOOSE_CHILD, Routes.CHOOSE_BUDDY, Routes.CHILD_HOME,
        Routes.STEP_BY_STEP_TASK, Routes.TASK_COMPLETED, Routes.CHILD_TASKS,
        Routes.CHILD_REWARDS, Routes.MY_REWARDS, Routes.CHILD_PROFILE
    )
    LaunchedEffect(childSessionActive) {
        val auth = AuthRepository()
        val deviceUid = auth.currentUserId
        if (childSessionActive && auth.isAnonymous && deviceUid != null) {
            try {
                PairingRequestRepository().observeRequest(deviceUid).collect { request ->
                    if (request?.status == "revoked" && auth.currentUserId == deviceUid) {
                        auth.signOut()
                        navController.navigate(Routes.CHILD_ENTERCODE) {
                            popUpTo(navController.graph.id) { inclusive = false }
                            launchSingleTop = true
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("TinyStepsPairing", "Unable to monitor device connection", e)
            }
        }
    }
    NavHost(
        navController = navController,
        startDestination = Routes.SPLASH,
        modifier = modifier
    ) {

        // Splash: restore the existing device connection before showing role selection.
        composable(Routes.SPLASH) {
            SplashScreen()
            LaunchedEffect(Unit) {
                delay(2000L)
                val auth = AuthRepository()
                val uid = auth.currentUserId
                val destination = when {
                    uid == null -> Routes.ROLE_SELECTION
                    !auth.isAnonymous -> try {
                        when (auth.getCurrentUserRole()) {
                            UserRole.PARENT, UserRole.TEACHER -> Routes.PARENT_HOME
                            else -> {
                                auth.signOut()
                                Routes.PARENT_SIGNIN
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.e("TinyStepsAuth", "Unable to restore adult session", e)
                        Routes.PARENT_SIGNIN
                    }
                    else -> try {
                        val request = PairingRequestRepository().getRequest(uid)
                        if (request != null && request.status == "approved" &&
                            request.deviceUid == uid && request.requestId == uid &&
                            request.childId.isNotBlank() && request.parentId.isNotBlank()) {
                            val child = ChildRepository().getLinkedChild()
                                ?: error("Linked child profile not found")
                            check(child.childId == request.childId && child.parentId == request.parentId)
                            Log.d("TinyStepsPairing", "Existing approved child session restored")
                            if (child.buddyId.isBlank()) "choose_buddy?childId=${child.childId}"
                            else "child_home?childId=${child.childId}"
                        } else {
                            Log.d("TinyStepsPairing", "No valid approved connection; status=${request?.status}")
                            when (request?.status) {
                                "revoked" -> {
                                    auth.signOut()
                                    Routes.CHILD_ENTERCODE
                                }
                                "pending" -> Routes.CHILD_ENTERCODE
                                else -> Routes.ROLE_SELECTION
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.e("TinyStepsPairing", "Unable to restore child session", e)
                        Routes.CHILD_ENTERCODE
                    }
                }
                navController.navigate(destination) {
                    popUpTo(Routes.SPLASH) { inclusive = true }
                    launchSingleTop = true
                }
            }
        }

        // Role selection
        composable(Routes.ROLE_SELECTION) {
            RoleSelectionRoute(
                onParentContinue = {
                    navController.navigate(Routes.PARENT_SIGNIN)
                },
                onChildContinue = {
                    navController.navigate(Routes.CHILD_ENTERCODE)
                }
            )
        }

        // Parent sign in
        composable(Routes.PARENT_SIGNIN) {
            SignInRoute(
                onSignInSuccess = {
                    navController.navigate(Routes.PARENT_HOME) {
                        popUpTo(Routes.ROLE_SELECTION) {
                            inclusive = true
                        }
                    }
                },
                onCreateAccount = {
                    navController.navigate(Routes.CREATE_ACCOUNT)
                },
                onBack = {
                    navController.popBackStack()
                }
            )
        }

        // Create account
        composable(Routes.CREATE_ACCOUNT) {
            CreateAccountRoute(
                onAccountCreated = {
                    navController.navigate(Routes.PARENT_HOME) {
                        popUpTo(Routes.ROLE_SELECTION) {
                            inclusive = true
                        }
                    }
                },
                onBack = {
                    navController.popBackStack()
                }
            )
        }

        // Parent home
        composable(Routes.PARENT_HOME) {
            val viewModel: ParentHomeViewModel = viewModel()

            LaunchedEffect(Unit) {
                viewModel.onTabSelected(ParentTab.HOME)
            }

            ParentHomeRoute(
                viewModel = viewModel,
                onTaskClick = { taskId, childId ->
                    navController.navigate("task_details/$taskId?childId=$childId")
                },
                onNewTask = {
                    navController.navigate(Routes.CREATE_TASK)
                },
                onNotifications = {
                    navController.navigate(Routes.NOTIFICATIONS)
                },
                onTabSelected = { tab ->
                    navController.navigateToParentTab(tab)
                }
            )
        }

        // Children list
        composable(Routes.CHILDREN_LIST) {
            val viewModel: MyChildrenViewModel = viewModel()

            LaunchedEffect(Unit) {
                viewModel.onTabSelected(ParentTab.SETTINGS)
            }

            MyChildrenRoute(
                viewModel = viewModel,
                managementMode = true,
                onChildClick = { childId ->
                    navController.navigate("add_edit_child?childId=$childId")
                },
                onAddChild = {
                    navController.navigate("add_edit_child?childId=new")
                },
                onTabSelected = { tab ->
                    navController.navigateToParentTab(tab)
                }
            )
        }

        composable(Routes.CHILDREN_PROGRESS) {
            ChildrenProgressRoute(
                onChildClick = { childId ->
                    navController.navigate("child_report/$childId")
                },
                onTabSelected = { tab ->
                    navController.navigateToParentTab(tab)
                }
            )
        }

        // Rewards list
        composable(Routes.REWARDS_LIST) {
            val viewModel: RewardsViewModel = viewModel()

            LaunchedEffect(Unit) {
                viewModel.onTabSelected(ParentTab.REWARDS)
            }

            RewardsRoute(
                viewModel = viewModel,
                onRewardClick = { rewardId ->
                    navController.navigate(
                        "add_edit_reward?rewardId=$rewardId"
                    )
                },
                onAddReward = {
                    navController.navigate(
                        "add_edit_reward?rewardId=new"
                    )
                },
                onRequestsClick = {
                    navController.navigate(Routes.REWARD_REQUESTS)
                },
                onTabSelected = { tab ->
                    navController.navigateToParentTab(tab)
                }
            )
        }

        // Reward requests
        composable(Routes.REWARD_REQUESTS) {
            val viewModel: RewardRequestsViewModel = viewModel()

            LaunchedEffect(Unit) {
                viewModel.onTabSelected(ParentTab.REWARDS)
            }

            RewardRequestsRoute(
                viewModel = viewModel,
                onRewardsClick = {
                    navController.navigate(Routes.REWARDS_LIST) {
                        popUpTo(Routes.REWARDS_LIST) {
                            inclusive = true
                        }
                    }
                },
                onTabSelected = { tab ->
                    navController.navigateToParentTab(tab)
                }
            )
        }

        // Child report
        composable(Routes.CHILD_REPORT) { backStackEntry ->
            val childId =
                backStackEntry.arguments?.getString("childId") ?: "1"

            ChildReportRoute(
                childId = childId,
                onTaskClick = { taskId ->
                    navController.navigate("task_details/$taskId?childId=$childId")
                },
                onBack = {
                    navController.popBackStack()
                }
            )
        }

        // Add or edit child
        composable(Routes.ADD_EDIT_CHILD) { backStackEntry ->
            val childId =
                backStackEntry.arguments?.getString("childId")

            AddEditChildRoute(
                childId = if (
                    childId.isNullOrBlank() || childId == "new"
                ) null else childId,
                onSaveSuccess = {
                    navController.popBackStack()
                },
                onBack = {
                    navController.popBackStack()
                },
                onOpenLinkDevice = { id ->
                    navController.navigate(
                        "link_device?childId=$id"
                    )
                }
            )
        }

        // Link device
        composable(Routes.LINK_DEVICE) { backStackEntry ->
            val childId =
                backStackEntry.arguments?.getString("childId") ?: "1"

            LinkDeviceRoute(
                childId = childId,
                onDone = {
                    navController.popBackStack()
                },
                onBack = {
                    navController.popBackStack()
                }
            )
        }

        // Task details
        composable(
            route = Routes.TASK_DETAILS,
            arguments = listOf(navArgument("childId") {
                type = NavType.StringType
                defaultValue = ""
            })
        ) { backStackEntry ->
            val taskId =
                backStackEntry.arguments?.getString("taskId") ?: "t1"

            TaskDetailsRoute(
                taskId = taskId,
                childId = backStackEntry.arguments?.getString("childId").orEmpty(),
                onEditTask = { id ->
                    navController.navigate("edit_task/$id")
                },
                onDeleteSuccess = {
                    navController.popBackStack()
                },
                onBack = {
                    navController.popBackStack()
                }
            )
        }

        // Create task
        composable(Routes.CREATE_TASK) {
            CreateTaskRoute(
                taskId = null,
                onBack = {
                    navController.popBackStack()
                },
                onTaskSaved = {
                    navController.popBackStack()
                },
                onAddEditStep = { stepId ->
                    val targetStep = stepId ?: ""

                    navController.navigate(
                        "add_edit_step?taskId=new&stepId=$targetStep"
                    )
                }
            )
        }

        // Edit task
        composable(Routes.EDIT_TASK) { backStackEntry ->
            val taskId =
                backStackEntry.arguments?.getString("taskId") ?: ""

            CreateTaskRoute(
                taskId = taskId,
                onBack = {
                    navController.popBackStack()
                },
                onTaskSaved = {
                    navController.popBackStack()
                },
                onAddEditStep = { stepId ->
                    val targetStep = stepId ?: ""

                    navController.navigate(
                        "add_edit_step?taskId=$taskId&stepId=$targetStep"
                    )
                }
            )
        }

        // Add or edit step
        composable(Routes.ADD_EDIT_STEP) { backStackEntry ->
            val taskId =
                backStackEntry.arguments?.getString("taskId") ?: ""

            val stepId =
                backStackEntry.arguments?.getString("stepId")

            val taskEntry = remember(backStackEntry) {
                navController.previousBackStackEntry
            }
            if (taskEntry == null || taskEntry.destination.route !in
                setOf(Routes.CREATE_TASK, Routes.EDIT_TASK)) {
                LaunchedEffect(backStackEntry) {
                    navController.popBackStack()
                }
                return@composable
            }

            val taskViewModel: CreateTaskViewModel = viewModel(viewModelStoreOwner = taskEntry)
            val editingStepId = stepId?.takeIf { it.isNotBlank() }
            val existingStep = taskViewModel.uiState.steps.firstOrNull { it.id == editingStepId }
            if (editingStepId != null && existingStep == null) {
                LaunchedEffect(backStackEntry) {
                    navController.popBackStack()
                }
                return@composable
            }

            AddEditStepRoute(
                taskId = taskId,
                stepId = editingStepId,
                existingStep = existingStep,
                stepsCount = taskViewModel.uiState.steps.size,
                onSaveSuccess = { step ->
                    if (navController.currentBackStackEntry == backStackEntry) {
                        taskViewModel.onSaveStep(step)
                        navController.popBackStack()
                    }
                },
                onDeleteSuccess = { id ->
                    if (navController.currentBackStackEntry == backStackEntry) {
                        taskViewModel.onDeleteStep(id)
                        navController.popBackStack()
                    }
                },
                onBack = {
                    navController.popBackStack()
                }
            )
        }

        // Add or edit reward
        composable(Routes.ADD_EDIT_REWARD) { backStackEntry ->
            val rewardId =
                backStackEntry.arguments?.getString("rewardId")

            AddEditRewardRoute(
                rewardId = if (
                    rewardId.isNullOrBlank() || rewardId == "new"
                ) null else rewardId,
                onSaveSuccess = {
                    navController.popBackStack()
                },
                onBack = {
                    navController.popBackStack()
                }
            )
        }

        // Notifications
        composable(Routes.NOTIFICATIONS) {
            NotificationsRoute(
                onNotificationClick = { _, type, relatedId ->
                    when (type) {
                        NotificationType.REWARD_REQUEST -> {
                            navController.navigate(
                                Routes.REWARD_REQUESTS
                            )
                        }

                        NotificationType.STEP_COMPLETED,
                        NotificationType.TASK_STARTED,
                        NotificationType.TASK_COMPLETED -> {
                            val targetTask = relatedId ?: "t1"

                            navController.navigate(
                                "task_details/$targetTask"
                            )
                        }

                        NotificationType.BADGE_EARNED,
                        NotificationType.STARS_EARNED -> {
                            val targetChild = relatedId ?: "1"

                            navController.navigate(
                                "child_report/$targetChild"
                            )
                        }
                    }
                },
                onBack = {
                    navController.popBackStack()
                }
            )
        }

        // Settings
        composable(Routes.SETTINGS_LIST) {
            val viewModel: SettingsViewModel = viewModel()

            LaunchedEffect(Unit) {
                viewModel.onTabSelected(ParentTab.SETTINGS)
            }

            SettingsRoute(
                viewModel = viewModel,
                onProfileClick = {
                    navController.navigate(Routes.PROFILE)
                },
                onChangePassword = {
                    navController.navigate(Routes.CHANGE_PASSWORD)
                },
                onManageChildren = {
                    navController.navigate(Routes.CHILDREN_LIST) { launchSingleTop = true }
                },
                onLinkDevice = {
                    navController.navigate(
                        "choose_child?mode=link"
                    )
                },
                onSwitchAccount = {
                    AuthRepository().signOut()
                    navController.navigate(Routes.ROLE_SELECTION) {
                        popUpTo(0) {
                            inclusive = true
                        }
                        launchSingleTop = true
                    }
                },
                onSignOut = {
                    AuthRepository().signOut()
                    navController.navigate(Routes.ROLE_SELECTION) {
                        popUpTo(0) {
                            inclusive = true
                        }
                        launchSingleTop = true
                    }
                },
                onTabSelected = { tab ->
                    navController.navigateToParentTab(tab)
                }
            )
        }

        // Parent profile
        composable(Routes.PROFILE) {
            ParentProfileRoute(
                onSaveSuccess = {
                    navController.popBackStack()
                },
                onBack = {
                    navController.popBackStack()
                },
                onChildrenClick = {
                    navController.navigate(Routes.CHILDREN_LIST) { launchSingleTop = true }
                }
            )
        }

        // Change password
        composable(Routes.CHANGE_PASSWORD) {
            ChangePasswordRoute(
                onUpdateSuccess = {
                    navController.popBackStack()
                },
                onBack = {
                    navController.popBackStack()
                }
            )
        }

        // Child enter code
        composable(Routes.CHILD_ENTERCODE) {
            EnterCodeRoute(
                onConnectSuccess = { linkedChildId ->
                    navController.navigate(
                        "choose_buddy?childId=$linkedChildId"
                    ) {
                        popUpTo(Routes.ROLE_SELECTION) {
                            inclusive = true
                        }
                    }
                },
                onBack = {
                    val auth = AuthRepository()
                    if (auth.isAnonymous) auth.signOut()
                    navController.navigate(Routes.ROLE_SELECTION) {
                        popUpTo(navController.graph.id) { inclusive = false }
                        launchSingleTop = true
                    }
                }
            )
        }

        // Choose child
        composable(Routes.CHOOSE_CHILD) { backStackEntry ->
            val mode =
                backStackEntry.arguments?.getString("mode") ?: "buddy"

            ChooseChildRoute(
                onChildChosen = { childId ->
                    if (mode == "link") {
                        navController.navigate(
                            "link_device?childId=$childId"
                        )
                    } else {
                        navController.navigate(
                            "choose_buddy?childId=$childId"
                        )
                    }
                },
                onBack = {
                    navController.popBackStack()
                }
            )
        }

        // Choose buddy
        composable(Routes.CHOOSE_BUDDY) { backStackEntry ->
            val childId =
                backStackEntry.arguments?.getString("childId") ?: "1"

            ChooseBuddyRoute(
                childId = childId,
                onContinue = { id ->
                    navController.navigate(
                        "child_home?childId=$id"
                    ) {
                        popUpTo(Routes.ROLE_SELECTION) {
                            inclusive = true
                        }
                    }
                },
                onBack = {
                    navController.popBackStack()
                }
            )
        }

        // Child home
        composable(Routes.CHILD_HOME) { backStackEntry ->
            val childId =
                backStackEntry.arguments?.getString("childId") ?: "1"

            val viewModel: ChildHomeViewModel = viewModel()

            LaunchedEffect(childId) {
                viewModel.onTabSelected(ChildTab.HOME)
            }

            ChildHomeRoute(
                childId = childId,
                viewModel = viewModel,
                onOpenTask = { taskId ->
                    navController.navigate(
                        "step_by_step_task/$taskId?childId=$childId"
                    )
                },
                onAvatarClick = {
                    navController.navigate(Routes.CHOOSE_CHILD)
                },
                onTabSelected = { tab ->
                    when (tab) {
                        ChildTab.HOME -> {
                            // Already on Child Home
                        }

                        ChildTab.MY_TASKS -> {
                            navController.navigate(
                                "child_tasks?childId=$childId"
                            )
                        }

                        ChildTab.REWARDS -> {
                            navController.navigate(
                                "child_rewards?childId=$childId"
                            )
                        }

                        ChildTab.ME -> {
                            navController.navigate(
                                "child_profile?childId=$childId"
                            )
                        }
                    }
                }
            )
        }

        // Child tasks
        composable(Routes.CHILD_TASKS) { backStackEntry ->
            val childId =
                backStackEntry.arguments?.getString("childId") ?: "1"

            val viewModel: MyTasksViewModel = viewModel()

            LaunchedEffect(childId) {
                viewModel.onTabSelected(ChildTab.MY_TASKS)
            }

            MyTasksRoute(
                childId = childId,
                viewModel = viewModel,
                onOpenTask = { taskId ->
                    navController.navigate(
                        "step_by_step_task/$taskId?childId=$childId"
                    )
                },
                onTabSelected = { tab ->
                    when (tab) {
                        ChildTab.HOME -> {
                            navController.navigate(
                                "child_home?childId=$childId"
                            )
                        }

                        ChildTab.MY_TASKS -> {
                            // Already on My Tasks
                        }

                        ChildTab.REWARDS -> {
                            navController.navigate(
                                "child_rewards?childId=$childId"
                            )
                        }

                        ChildTab.ME -> {
                            navController.navigate(
                                "child_profile?childId=$childId"
                            )
                        }
                    }
                }
            )
        }

        // Step-by-step task
        composable(Routes.STEP_BY_STEP_TASK) { backStackEntry ->
            val taskId =
                backStackEntry.arguments?.getString("taskId") ?: "t1"

            val childId =
                backStackEntry.arguments?.getString("childId") ?: "1"

            StepByStepTaskRoute(
                taskId = taskId,
                childId = childId,
                onTaskCompleted = { tId, cId ->
                    navController.navigate(
                        "task_completed?taskId=$tId&childId=$cId"
                    ) {
                        popUpTo("child_tasks?childId=$cId")
                    }
                },
                onClose = {
                    navController.popBackStack()
                }
            )
        }

        // Task completed
        composable(Routes.TASK_COMPLETED) { backStackEntry ->
            val taskId =
                backStackEntry.arguments?.getString("taskId") ?: "t1"

            val childId =
                backStackEntry.arguments?.getString("childId") ?: "1"

            TaskCompletedRoute(
                taskId = taskId,
                childId = childId,
                onBackToMyTasks = {
                    navController.navigate(
                        "child_tasks?childId=$childId"
                    ) {
                        popUpTo("child_tasks?childId=$childId") {
                            inclusive = true
                        }
                    }
                },
                onGoHome = {
                    navController.navigate(
                        "child_home?childId=$childId"
                    ) {
                        popUpTo("child_home?childId=$childId") {
                            inclusive = true
                        }
                    }
                }
            )
        }

        // Child rewards
        composable(Routes.CHILD_REWARDS) { backStackEntry ->
            val childId =
                backStackEntry.arguments?.getString("childId") ?: "1"

            val viewModel: RewardsStoreViewModel = viewModel()

            LaunchedEffect(childId) {
                viewModel.onTabSelected(ChildTab.REWARDS)
            }

            RewardsStoreRoute(
                childId = childId,
                viewModel = viewModel,
                onMyRewardsClick = {
                    navController.navigate(
                        "my_rewards?childId=$childId"
                    )
                },
                onTabSelected = { tab ->
                    when (tab) {
                        ChildTab.HOME -> {
                            navController.navigate(
                                "child_home?childId=$childId"
                            )
                        }

                        ChildTab.MY_TASKS -> {
                            navController.navigate(
                                "child_tasks?childId=$childId"
                            )
                        }

                        ChildTab.REWARDS -> {
                            // Already on Rewards Store
                        }

                        ChildTab.ME -> {
                            navController.navigate(
                                "child_profile?childId=$childId"
                            )
                        }
                    }
                }
            )
        }

        // My rewards
        composable(Routes.MY_REWARDS) { backStackEntry ->
            val childId =
                backStackEntry.arguments?.getString("childId") ?: "1"

            val viewModel: MyRewardsViewModel = viewModel()

            LaunchedEffect(childId) {
                viewModel.onTabSelected(ChildTab.REWARDS)
            }

            MyRewardsRoute(
                childId = childId,
                viewModel = viewModel,
                onBack = {
                    navController.popBackStack()
                },
                onTabSelected = { tab ->
                    when (tab) {
                        ChildTab.HOME -> {
                            navController.navigate(
                                "child_home?childId=$childId"
                            )
                        }

                        ChildTab.MY_TASKS -> {
                            navController.navigate(
                                "child_tasks?childId=$childId"
                            )
                        }

                        ChildTab.REWARDS -> {
                            navController.navigate(
                                "child_rewards?childId=$childId"
                            )
                        }

                        ChildTab.ME -> {
                            navController.navigate(
                                "child_profile?childId=$childId"
                            )
                        }
                    }
                }
            )
        }

        // Child profile
        composable(Routes.CHILD_PROFILE) { backStackEntry ->
            val childId =
                backStackEntry.arguments?.getString("childId") ?: "1"

            val viewModel: ChildProfileViewModel = viewModel()

            LaunchedEffect(childId) {
                viewModel.onTabSelected(ChildTab.ME)
            }

            ChildProfileRoute(
                childId = childId,
                viewModel = viewModel,
                onChangeBuddy = { id ->
                    navController.navigate(
                        "choose_buddy?childId=$id"
                    )
                },
                onTabSelected = { tab ->
                    when (tab) {
                        ChildTab.HOME -> {
                            navController.navigate(
                                "child_home?childId=$childId"
                            )
                        }

                        ChildTab.MY_TASKS -> {
                            navController.navigate(
                                "child_tasks?childId=$childId"
                            )
                        }

                        ChildTab.REWARDS -> {
                            navController.navigate(
                                "child_rewards?childId=$childId"
                            )
                        }

                        ChildTab.ME -> {
                            // Already on Child Profile
                        }
                    }
                }
            )
        }
    }
}

private fun NavHostController.navigateToParentTab(tab: ParentTab) {
    val targetRoute = when (tab) {
        ParentTab.HOME -> Routes.PARENT_HOME
        ParentTab.CHILDREN -> Routes.CHILDREN_PROGRESS
        ParentTab.REWARDS -> Routes.REWARDS_LIST
        ParentTab.SETTINGS -> Routes.SETTINGS_LIST
    }

    if (currentDestination?.route == targetRoute) return
    if (currentDestination?.route == Routes.CHILDREN_LIST && tab == ParentTab.SETTINGS) {
        if (popBackStack(Routes.SETTINGS_LIST, false)) return
    }

    navigate(targetRoute) {
        popUpTo(Routes.PARENT_HOME) {
            saveState = true
        }
        launchSingleTop = true
        restoreState = true
    }
}
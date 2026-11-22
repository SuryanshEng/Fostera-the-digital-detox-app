package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.core.configureAppCheck
import com.example.data.remote.attemptAutoSignIn
import com.example.data.remote.authStateFlow
import com.example.data.remote.signOutUser
import com.example.domain.model.InstalledAppInfo
import com.example.system.DataCollectorService
import com.example.system.FocusMonitorService
import com.example.ui.FosteraViewModel
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.CoachScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.FocusScreen
import com.example.ui.screens.RewardsScreen
import com.example.ui.screens.RulesScreen
import com.example.ui.theme.FosteraTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth

private enum class FosteraDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    TODAY("today", R.string.nav_today, Icons.Rounded.Dashboard, Icons.Outlined.Dashboard),
    FOCUS("focus", R.string.nav_focus, Icons.Rounded.CenterFocusStrong, Icons.Outlined.CenterFocusStrong),
    RULES("rules", R.string.nav_rules, Icons.Rounded.Shield, Icons.Outlined.Shield),
    COACH("coach", R.string.nav_coach, Icons.Rounded.AutoAwesome, Icons.Outlined.AutoAwesome),
    REWARDS("rewards", R.string.nav_rewards, Icons.Rounded.EmojiEvents, Icons.Outlined.EmojiEvents)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure App Check with launch intent before any UI or Firebase operations
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            FosteraTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    FosteraAppRoot()
                }
            }
        }
    }
}

@Composable
fun FosteraAppRoot(auth: FirebaseAuth = Firebase.auth) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)

    LaunchedEffect(Unit) {
        if (auth.currentUser == null) {
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = {},
                onUnauthenticated = {},
                scope = scope
            )
        }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        val uid = user.uid
        key(uid) {
            FosteraAuthenticatedShell(
                currentUserId = uid,
                displayNameHint = user.displayName,
                onSignOut = {
                    DataCollectorService.stop(context)
                    FocusMonitorService.stop(context)
                    signOutUser(credentialManager, scope)
                }
            )
        }
    }
}

@Composable
private fun FosteraAuthenticatedShell(
    currentUserId: String,
    displayNameHint: String?,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val viewModel: FosteraViewModel = viewModel(
        key = currentUserId,
        factory = FosteraViewModel.provideFactory(currentUserId, displayNameHint)
    )

    val deviceSnapshot by viewModel.deviceSnapshot.collectAsStateWithLifecycle()
    val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
    val profileState by viewModel.userProfileState.collectAsStateWithLifecycle()
    val blockRulesState by viewModel.blockRulesState.collectAsStateWithLifecycle()
    val focusSessionsState by viewModel.focusSessionsState.collectAsStateWithLifecycle()
    val nudgesState by viewModel.nudgesState.collectAsStateWithLifecycle()
    val coachMessagesState by viewModel.coachMessagesState.collectAsStateWithLifecycle()
    val leaderboardState by viewModel.leaderboardState.collectAsStateWithLifecycle()
    val appUsageMetricsState by viewModel.appUsageMetricsState.collectAsStateWithLifecycle()
    val collectorStatus by viewModel.collectorStatus.collectAsStateWithLifecycle()
    val recentBlocks by viewModel.recentBlockEvents.collectAsStateWithLifecycle()
    val coachStreamState by viewModel.coachStreamState.collectAsStateWithLifecycle()
    val focusRemainingSeconds by viewModel.focusRemainingSeconds.collectAsStateWithLifecycle()
    val emergencyPauseUntilMs by viewModel.emergencyPauseUntilMs.collectAsStateWithLifecycle()
    val isSyncing by viewModel.isSyncing.collectAsStateWithLifecycle()
    val actionError by viewModel.actionError.collectAsStateWithLifecycle()
    val actionStatus by viewModel.actionStatus.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var prefilledRuleApp by remember { mutableStateOf<InstalledAppInfo?>(null) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = {}
    )

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    // Refresh real device permissions and UsageStats whenever user returns from Settings
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshDeviceTelemetry(syncCloud = true)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(actionError, actionStatus) {
        val msg = actionError ?: actionStatus
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessages()
        }
    }

    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    fun navigateTo(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar {
                        FosteraDestination.entries.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTo(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                modifier = Modifier.testTag("nav_${dest.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail {
                        FosteraDestination.entries.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTo(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = stringResource(dest.labelRes)
                                    )
                                },
                                label = { Text(stringResource(dest.labelRes)) },
                                modifier = Modifier.testTag("rail_${dest.route}")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    NavHost(
                        navController = navController,
                        startDestination = FosteraDestination.TODAY.route
                    ) {
                        composable(FosteraDestination.TODAY.route) {
                            DashboardScreen(
                                deviceSnapshot = deviceSnapshot,
                                profileState = profileState,
                                nudgesState = nudgesState,
                                appUsageMetricsState = appUsageMetricsState,
                                collectorStatus = collectorStatus,
                                recentBlocks = recentBlocks,
                                isSyncing = isSyncing,
                                onRefresh = { viewModel.refreshDeviceTelemetry(syncCloud = true) },
                                onToggleCollector = viewModel::toggleDataCollector,
                                onNavigateToFocus = { navigateTo(FosteraDestination.FOCUS.route) },
                                onQuickLimitApp = { app ->
                                    prefilledRuleApp = InstalledAppInfo(app.packageName, app.appName)
                                    navigateTo(FosteraDestination.RULES.route)
                                },
                                onGenerateNudge = viewModel::generateSmartNudge,
                                onActNudge = viewModel::actOnNudge,
                                onDismissNudge = viewModel::dismissNudge
                            )
                        }

                        composable(FosteraDestination.FOCUS.route) {
                            FocusScreen(
                                focusSessionsState = focusSessionsState,
                                focusRemainingSeconds = focusRemainingSeconds,
                                installedApps = installedApps,
                                deviceSnapshot = deviceSnapshot,
                                onStartFocus = viewModel::startFocusSession,
                                onEndFocus = viewModel::endActiveFocusSession
                            )
                        }

                        composable(FosteraDestination.RULES.route) {
                            RulesScreen(
                                rulesState = blockRulesState,
                                installedApps = installedApps,
                                prefilledApp = prefilledRuleApp,
                                onClearPrefilledApp = { prefilledRuleApp = null },
                                onSaveRule = viewModel::saveBlockRule,
                                onToggleRule = viewModel::toggleBlockRule,
                                onDeleteRule = viewModel::deleteBlockRule
                            )
                        }

                        composable(FosteraDestination.COACH.route) {
                            CoachScreen(
                                messagesState = coachMessagesState,
                                streamState = coachStreamState,
                                deviceSnapshot = deviceSnapshot,
                                onSendQuestion = viewModel::askAiCoach,
                                onClearHistory = viewModel::clearCoachHistory
                            )
                        }

                        composable(FosteraDestination.REWARDS.route) {
                            RewardsScreen(
                                currentUserId = currentUserId,
                                profileState = profileState,
                                leaderboardState = leaderboardState,
                                emergencyPauseUntilMs = emergencyPauseUntilMs,
                                onUpdateSettings = viewModel::updateUserSettings,
                                onTogglePause = { viewModel.toggleEmergencyPause(15) },
                                onSignOut = onSignOut
                            )
                        }
                    }
                }
            }
        }
    }
}

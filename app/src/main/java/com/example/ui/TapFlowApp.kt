package com.example.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.ManualStepsScreen
import com.example.ui.screens.SetupScreen

object TapFlowRoutes {
    const val DASHBOARD = "dashboard"
    const val STEPS = "steps"
    const val SETUP = "setup"
}

private data class NavItem(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val navItems = listOf(
    NavItem(
        route = TapFlowRoutes.DASHBOARD,
        label = "Dashboard",
        selectedIcon = Icons.Rounded.Dashboard,
        unselectedIcon = Icons.Outlined.Dashboard,
        testTag = "nav_dashboard"
    ),
    NavItem(
        route = TapFlowRoutes.STEPS,
        label = "Steps",
        selectedIcon = Icons.Rounded.TouchApp,
        unselectedIcon = Icons.Outlined.TouchApp,
        testTag = "nav_steps"
    ),
    NavItem(
        route = TapFlowRoutes.SETUP,
        label = "Setup",
        selectedIcon = Icons.Rounded.Tune,
        unselectedIcon = Icons.Outlined.Tune,
        testTag = "nav_setup"
    )
)

@Composable
fun TapFlowApp(viewModel: MainViewModel) {
    val navController = rememberNavController()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val runtimeState by viewModel.runtimeState.collectAsStateWithLifecycle()
    val isAccessibilityEnabled by viewModel.isAccessibilityEnabledInSettings.collectAsStateWithLifecycle()
    val manualSteps by viewModel.manualSteps.collectAsStateWithLifecycle()
    val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val isWideScreen = LocalConfiguration.current.screenWidthDp >= 600

    fun navigateToTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
            if (!isWideScreen) {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    navItems.forEach { item ->
                        val selected = currentDestination?.hierarchy?.any { it.route == item.route } == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = { navigateToTab(item.route) },
                            icon = {
                                Icon(
                                    imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                    contentDescription = item.label
                                )
                            },
                            label = { Text(item.label) },
                            modifier = Modifier.testTag(item.testTag)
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
            if (isWideScreen) {
                NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                    navItems.forEach { item ->
                        val selected = currentDestination?.hierarchy?.any { it.route == item.route } == true
                        NavigationRailItem(
                            selected = selected,
                            onClick = { navigateToTab(item.route) },
                            icon = {
                                Icon(
                                    imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                    contentDescription = item.label
                                )
                            },
                            label = { Text(item.label) },
                            modifier = Modifier.testTag(item.testTag)
                        )
                    }
                }
            }

            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter
            ) {
                NavHost(
                    navController = navController,
                    startDestination = TapFlowRoutes.DASHBOARD
                ) {
                    composable(TapFlowRoutes.DASHBOARD) {
                        DashboardScreen(
                            settings = settings,
                            runtimeState = runtimeState,
                            isAccessibilityEnabledInSystem = isAccessibilityEnabled,
                            manualSteps = manualSteps,
                            onEnableAccessibility = viewModel::openAccessibilitySettings,
                            onStartAutomation = viewModel::startAutomation,
                            onPauseOrResume = viewModel::pauseOrResumeAutomation,
                            onStopAutomation = viewModel::stopAutomation,
                            onTestLaunchApp = viewModel::testOpenLaunchApp,
                            onRepeatCountChange = viewModel::setRepeatCount,
                            onToggleContinuousLoop = viewModel::toggleContinuousLoop,
                            onClearLogs = viewModel::clearLogs,
                            onNavigateToSteps = { navigateToTab(TapFlowRoutes.STEPS) },
                            onNavigateToSetup = { navigateToTab(TapFlowRoutes.SETUP) }
                        )
                    }
                    composable(TapFlowRoutes.STEPS) {
                        ManualStepsScreen(
                            steps = manualSteps,
                            isServiceConnected = runtimeState.isServiceConnected || isAccessibilityEnabled,
                            onAddStep = viewModel::addManualStep,
                            onUpdateStep = viewModel::updateManualStep,
                            onToggleStep = viewModel::toggleManualStep,
                            onMoveStep = viewModel::moveManualStep,
                            onDeleteStep = viewModel::deleteManualStep,
                            onPickLocationOnScreen = viewModel::startPickLocationForStep,
                            onResetDefaults = viewModel::resetDefaultManualSteps
                        )
                    }
                    composable(TapFlowRoutes.SETUP) {
                        SetupScreen(
                            settings = settings,
                            installedApps = installedApps,
                            isServiceConnected = runtimeState.isServiceConnected || isAccessibilityEnabled,
                            onRefreshInstalledApps = viewModel::refreshInstalledApps,
                            onToggleCustomLaunchApp = viewModel::toggleCustomLaunchApp,
                            onLaunchAppNameChange = viewModel::updateLaunchAppName,
                            onSelectLaunchApp = viewModel::selectLaunchApp,
                            onTestLaunchApp = viewModel::testOpenLaunchApp,
                            onTargetCloneAppNameChange = viewModel::updateTargetCloneAppName,
                            onSelectTargetCloneApp = viewModel::selectTargetCloneApp,
                            onRepeatCountChange = viewModel::setRepeatCount,
                            onToggleContinuousLoop = viewModel::toggleContinuousLoop,
                            onToggleSmartAdSkip = viewModel::toggleSmartAdSkip,
                            onToggleFloatingController = viewModel::toggleFloatingController,
                            onToggleTapIndicator = viewModel::toggleTapIndicator,
                            onAdWaitSecondsChange = viewModel::updateAdWaitSeconds,
                            onMaxAdSkipClicksChange = viewModel::updateMaxAdSkipClicks,
                            onStepDelayChange = viewModel::updateStepDelayMs
                        )
                    }
                }
            }
        }
    }
}

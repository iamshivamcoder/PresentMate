package com.example.presentmate

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import com.example.presentmate.ui.components.SessionReminderDialog
import com.example.presentmate.ui.components.StudyRecapDialog
import com.example.presentmate.ui.screens.*
import com.example.presentmate.ui.screens.auth.*
import com.example.presentmate.ui.theme.LocalAppBackgroundBrush
import com.example.presentmate.ui.theme.LocalIsVibrantTheme
import kotlinx.coroutines.launch

// Sealed class for Navigation items
sealed class Screen(val route: String, val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector) {
    object Home : Screen("main", "Home", Icons.Filled.Home)
    object Overview : Screen("overview", "Overview", Icons.Filled.BarChart)
    object Location : Screen("location", "Location", Icons.Filled.LocationOn)
    object Settings : Screen("settings", "Settings", Icons.Filled.Settings)
    object AboutDeveloper : Screen("aboutDeveloper", "About Developer", Icons.Filled.Info)
    object ActivityVerification : Screen("activityVerification", "Activity", Icons.Filled.Checklist)
}

val navItems = listOf(
    Screen.Home,
    Screen.Overview,
    Screen.ActivityVerification,
    Screen.Location,
    Screen.Settings
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppNavigation() {
    val navController = rememberNavController()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val isVibrant = LocalIsVibrantTheme.current
    val bgBrush = LocalAppBackgroundBrush.current

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val currentRoute = currentDestination?.route
    val baseRoute = currentRoute?.substringBefore("?")

    val isHomeScreen = baseRoute == Screen.Home.route

    var currentScreenTitle = navItems.find { it.route == baseRoute }?.label
    if (currentScreenTitle == null) { // Handle titles for screens not in bottom nav
        currentScreenTitle = when (baseRoute) {
            "recycleBin" -> "Recycle Bin"
            "helpScreen" -> "Help"
            "whyPresentMateScreen" -> "Why Present Mate?"
            "aboutDeveloper" -> "About the Developer"
            "locationPickerScreen" -> "Select Location"
            "geofenceScreen" -> "Geofences"
            "calendarSyncSettings" -> "Calendar Sync"
            "preferences" -> "Preferences"
            "notificationPreferences" -> "Notification Preferences"
            "aiPreferences" -> "AI Settings"
            "overviewPreferences" -> "Overview Preferences"
            "themePreferences" -> "App Theme"
            "changelog" -> "Changelog"
            "troubleshootScreen" -> "Troubleshoot"
            "manageProfile" -> "Manage Profile"
            "streakInsights" -> "Streak Insights"
            else -> "Present Mate"
        }
    }

    val authRoutes = listOf("welcome", "login", "signup", "reset_password")
    val routesWithoutBottomBar = listOf("locationPickerScreen", "aiAssistant", "chatHistory", "developer_ideas", "manageProfile") + authRoutes
    val routesWithCustomTopBar = listOf("locationPickerScreen", "aiAssistant", "chatHistory", "developer_ideas") + authRoutes

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = isHomeScreen, // Only enable gestures on the home screen
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = if (isVibrant) Color(0xF0121638) else DrawerDefaults.modalContainerColor
            ) {
                Spacer(Modifier.height(12.dp))
                navItems.forEach { screen ->
                    NavigationDrawerItem(
                        icon = { Icon(screen.icon, contentDescription = screen.label) },
                        label = { Text(screen.label) },
                        selected = currentDestination?.hierarchy?.any { it.route == screen.route } == true,
                        onClick = {
                            scope.launch {
                                drawerState.close()
                            }
                            navController.navigate(screen.route) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                    )
                }
            }
        }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (bgBrush != null) Modifier.background(bgBrush)
                    else Modifier.background(MaterialTheme.colorScheme.background)
                )
        ) {
            Scaffold(
                containerColor = if (isVibrant) Color.Transparent else MaterialTheme.colorScheme.background,
                topBar = {
                    if (baseRoute !in routesWithCustomTopBar) {
                        AppTopBar(
                            title = currentScreenTitle,
                            isHomeScreen = isHomeScreen,
                            onMenuClick = {
                                scope.launch {
                                    drawerState.open()
                                }
                            },
                            onBackClick = { navController.popBackStack() }
                        )
                    }
                },
                bottomBar = {
                    if (baseRoute !in routesWithoutBottomBar) {
                        AppBottomNavigationBar(navController = navController)
                    }
                },
                contentWindowInsets = WindowInsets(0),
                modifier = Modifier.fillMaxSize()
            ) { innerPadding ->
                val context = LocalContext.current
                val searchHistoryRepository = remember { SearchHistoryRepository(context) }
                val database = remember { com.example.presentmate.db.PresentMateDatabase.getDatabase(context) }
                val savedPlacesRepository = remember { com.example.presentmate.data.SavedPlacesRepository(database.savedPlaceDao()) }

                val startRoute = if (com.google.firebase.auth.FirebaseAuth.getInstance().currentUser != null) {
                    Screen.Home.route
                } else {
                    "auth_graph"
                }

                NavHost(
                    navController = navController,
                    startDestination = startRoute,
                    modifier = Modifier
                        .padding(innerPadding)
                        .consumeWindowInsets(innerPadding)
                ) {
                navigation(startDestination = "welcome", route = "auth_graph") {
                    composable("welcome") {
                        com.example.presentmate.ui.theme.auth.AuthTheme {
                            WelcomeScreen(
                                onGetStarted = { navController.navigate("login") }
                            )
                        }
                    }
                    composable("login") {
                        com.example.presentmate.ui.theme.auth.AuthTheme {
                            LoginScreen(
                                onLoginSuccess = {
                                    navController.navigate(Screen.Home.route) {
                                        popUpTo("auth_graph") { inclusive = true }
                                    }
                                },
                                onNavigateToSignUp = { navController.navigate("signup") },
                                onNavigateToResetPassword = { navController.navigate("reset_password") }
                            )
                        }
                    }
                    composable("signup") {
                        com.example.presentmate.ui.theme.auth.AuthTheme {
                            SignUpScreen(
                                onNavigateBack = { navController.popBackStack() },
                                onSignUpSuccess = {
                                    navController.navigate(Screen.Home.route) {
                                        popUpTo("auth_graph") { inclusive = true }
                                    }
                                }
                            )
                        }
                    }
                    composable("reset_password") {
                        com.example.presentmate.ui.theme.auth.AuthTheme {
                            ResetPasswordScreen(
                                onNavigateBack = { navController.popBackStack() }
                            )
                        }
                    }
                }
                composable(Screen.Home.route) { AttendanceScreen(navController = navController) }
                composable(Screen.Overview.route) {
                    OverviewScreen(
                        onNavigateToStreakInsights = { navController.navigate("streakInsights") }
                    )
                }
                composable("streakInsights") { StreakInsightsScreen() }
                composable(Screen.Location.route) { LocationScreen(navController = navController) }
                composable("locationPickerScreen") {
                    LocationPickerScreen(
                        searchHistoryRepository = searchHistoryRepository,
                        savedPlacesRepository = savedPlacesRepository,
                        onLocationConfirmed = { _ ->
                            navController.popBackStack()
                        },
                        onNavigateBack = { navController.popBackStack() }
                    )
                }
                composable("geofenceScreen") { GeofenceScreen(navController = navController) }
                composable(Screen.Settings.route) { SettingsScreen(navController = navController) }
                composable(Screen.AboutDeveloper.route) {
                    AboutDeveloperScreen(
                        onNavigateToSecret = { navController.navigate("developer_ideas") }
                    )
                }
                composable("developer_ideas") {
                    DeveloperIdeasScreen(
                        onNavigateBack = { navController.popBackStack() }
                    )
                }
                composable("recycleBin") { RecycleBinScreen() }
                composable("helpScreen") { HelpScreen(_navController = navController) }
                composable("whyPresentMateScreen") { WhyPresentMateScreen(_navController = navController) }
                composable("calendarSyncSettings") { CalendarSyncSettingsScreen() }
                composable(
                    "aiAssistant?sessionId={sessionId}",
                    arguments = listOf(
                        androidx.navigation.navArgument("sessionId") {
                            type = androidx.navigation.NavType.StringType
                            nullable = true
                            defaultValue = null
                        }
                    )
                ) {
                    AIAssistantScreen(navController = navController)
                }
                composable("chatHistory") { ChatHistoryScreen(navController = navController) }
                composable("preferences") { PreferencesScreen(navController = navController) }
                composable("notificationPreferences") { NotificationPreferencesScreen() }
                composable("aiPreferences") { AIPreferencesScreen() }
                composable("overviewPreferences") {
                    OverviewPreferencesScreen()
                }
                composable("themePreferences") { ThemePreferencesScreen() }
                composable(Screen.ActivityVerification.route) { ActivityVerificationScreen() }
                composable("changelog") { ChangelogScreen() }
                composable("troubleshootScreen") { TroubleshootScreen(navController = navController) }
                composable("manageProfile") {
                    ManageProfileScreen(
                        onNavigateBack = { navController.popBackStack() }
                    )
                }
                }
            }
        }
    }

    // ── Notification-triggered dialog overlays ──────────────────────────────
    val recapLogId     by MainActivity.recapLogId
    val isRecapPartial by MainActivity.isRecapPartial
    val showReminder   by MainActivity.showReminderDialog
    val showStairActivity by MainActivity.showStairActivityDialog

    recapLogId?.let { logId ->
        StudyRecapDialog(
            logId = logId,
            isPartial = isRecapPartial,
            onDismiss = {
                MainActivity.recapLogId.value = null
                MainActivity.isRecapPartial.value = false
            }
        )
    }

    if (showReminder) {
        SessionReminderDialog(
            onDismiss = { MainActivity.showReminderDialog.value = false }
        )
    }

    if (showStairActivity) {
        com.example.presentmate.ui.components.AiActivityPromptDialog(
            onDismiss = { MainActivity.showStairActivityDialog.value = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppTopBar(title: String, isHomeScreen: Boolean, onMenuClick: () -> Unit, onBackClick: () -> Unit) {
    val isVibrant = LocalIsVibrantTheme.current
    TopAppBar(
        title = { Text(title) },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = if (isVibrant) Color.Transparent else MaterialTheme.colorScheme.surface
        ),
        navigationIcon = {
            if (isHomeScreen) {
                IconButton(onClick = onMenuClick) {
                    Icon(Icons.Filled.Menu, contentDescription = "Menu")
                }
            } else {
                IconButton(onClick = onBackClick) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            }
        }
    )
}

@Composable
fun AppBottomNavigationBar(navController: NavHostController) {
    val isVibrant = LocalIsVibrantTheme.current
    NavigationBar(
        containerColor = if (isVibrant) Color(0xD9101538) else NavigationBarDefaults.containerColor
    ) {
        val navBackStackEntry by navController.currentBackStackEntryAsState()
        val currentDestination = navBackStackEntry?.destination

        navItems.forEach { screen ->
            NavigationBarItem(
                icon = { Icon(screen.icon, contentDescription = screen.label) },
                label = { Text(screen.label) },
                selected = currentDestination?.hierarchy?.any { it.route == screen.route } == true,
                onClick = {
                    navController.navigate(screen.route) {
                        popUpTo(navController.graph.findStartDestination().id) {
                            saveState = true
                        }
                        launchSingleTop = true
                        restoreState = true
                    }
                }
            )
        }
    }
}

package com.example.presentmate

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MonetizationOn
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.DrawerDefaults
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import com.example.presentmate.ui.components.GeofenceExitDialog
import com.example.presentmate.ui.components.SessionReminderDialog
import com.example.presentmate.ui.components.StudyRecapDialog
import com.example.presentmate.ui.components.TopBarStreakActions
import com.example.presentmate.ui.screens.*
import com.example.presentmate.ui.screens.auth.*
import com.example.presentmate.ui.theme.LocalAppBackgroundBrush
import com.example.presentmate.ui.theme.LocalIsVibrantTheme
import com.example.presentmate.ui.theme.PresentMateVibrantGradients
import com.example.presentmate.viewmodel.AttendanceViewModel
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.launch

// Sealed class for Navigation items
sealed class Screen(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val unselectedIcon: ImageVector = icon
) {
    object Home : Screen("main", "Home", Icons.Filled.Home, Icons.Outlined.Home)
    object Overview : Screen("overview", "Overview", Icons.Filled.BarChart, Icons.Outlined.BarChart)
    object Location : Screen("location", "Location", Icons.Filled.LocationOn, Icons.Outlined.LocationOn)
    object Settings : Screen("settings", "Settings", Icons.Filled.Settings, Icons.Outlined.Settings)
    object AboutDeveloper : Screen("aboutDeveloper", "About Developer", Icons.Filled.Info, Icons.Outlined.Info)
    object ActivityVerification : Screen("activityVerification", "Activity", Icons.Filled.Checklist, Icons.Outlined.Checklist)
}

val navItems = listOf(
    Screen.Home,
    Screen.Overview,
    Screen.ActivityVerification,
    Screen.Location,
    Screen.Settings
)

private data class DrawerActionItem(
    val route: String,
    val label: String,
    val icon: ImageVector
)

private val drawerAccountItems = listOf(
    DrawerActionItem("manageProfile", "Profile", Icons.Filled.Person),
    DrawerActionItem("changelog", "Changelog", Icons.Filled.NewReleases),
    DrawerActionItem("streakInsights", "Streak Insights", Icons.Filled.LocalFireDepartment),
    DrawerActionItem("coins", "Coins & Shop", Icons.Filled.MonetizationOn),
    DrawerActionItem("helpScreen", "Help", Icons.AutoMirrored.Filled.HelpOutline)
)

private fun initialsFor(displayName: String?, email: String?): String {
    val source = displayName?.takeIf { it.isNotBlank() } ?: email?.substringBefore("@").orEmpty()
    val parts = source.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    return when {
        parts.size >= 2 -> "${parts[0].first()}${parts[1].first()}".uppercase()
        parts.size == 1 && parts[0].isNotEmpty() -> parts[0].take(2).uppercase()
        else -> ""
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppNavigation() {
    val navController = rememberNavController()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val isVibrant = LocalIsVibrantTheme.current
    val bgBrush = LocalAppBackgroundBrush.current
    val haptic = LocalHapticFeedback.current

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val currentRoute = currentDestination?.route
    val baseRoute = currentRoute?.substringBefore("?")

    val isHomeScreen = baseRoute == Screen.Home.route

    val auth = remember {
        try {
            FirebaseAuth.getInstance()
        } catch (_: Exception) {
            null
        }
    }
    var currentUser by remember(auth) { mutableStateOf(auth?.currentUser) }
    DisposableEffect(auth) {
        if (auth == null) return@DisposableEffect onDispose { }
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            currentUser = firebaseAuth.currentUser
        }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }

    val startRoute = remember(auth) {
        if (auth?.currentUser != null) Screen.Home.route else "auth_graph"
    }
    val tabRoutes = remember { navItems.map { it.route }.toSet() }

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
            "coins" -> "Coins & Shop"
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
                drawerContainerColor = if (isVibrant) Color(0xF0121638) else DrawerDefaults.modalContainerColor,
                windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Start)
            ) {
                val displayName = currentUser?.displayName?.takeIf { it.isNotBlank() } ?: "PresentMate User"
                val displayEmail = currentUser?.email?.takeIf { it.isNotBlank() } ?: "Tap to manage profile"
                val initials = remember(currentUser?.displayName, currentUser?.email) {
                    initialsFor(currentUser?.displayName, currentUser?.email)
                }

                Column(modifier = Modifier.fillMaxHeight()) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = 12.dp)
                    ) {
                        // Brand / Profile header
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 12.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    scope.launch { drawerState.close() }
                                    navController.navigate("manageProfile") {
                                        launchSingleTop = true
                                    }
                                },
                            shape = RoundedCornerShape(16.dp),
                            color = if (isVibrant) Color.Transparent else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(
                                        if (isVibrant) Modifier.background(PresentMateVibrantGradients.cardBrush)
                                        else Modifier
                                    )
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (initials.isNotEmpty()) {
                                        Text(
                                            text = initials,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Filled.Person,
                                            contentDescription = "Profile",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(26.dp)
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = displayName,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = displayEmail,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        Text(
                            text = "NAVIGATE",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 24.dp, top = 8.dp, bottom = 4.dp)
                        )
                        navItems.forEach { screen ->
                            val isSelected = currentDestination?.hierarchy?.any { it.route == screen.route } == true
                            NavigationDrawerItem(
                                icon = {
                                    Icon(
                                        imageVector = if (isSelected) screen.icon else screen.unselectedIcon,
                                        contentDescription = screen.label
                                    )
                                },
                                label = { Text(screen.label) },
                                selected = isSelected,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    scope.launch { drawerState.close() }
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

                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp))

                        Text(
                            text = "ACCOUNT & UPDATES",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 24.dp, top = 4.dp, bottom = 4.dp)
                        )
                        drawerAccountItems.forEach { item ->
                            val isSelected = baseRoute == item.route
                            NavigationDrawerItem(
                                icon = {
                                    Icon(
                                        imageVector = item.icon,
                                        contentDescription = item.label
                                    )
                                },
                                label = { Text(item.label) },
                                selected = isSelected,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    scope.launch {
                                        drawerState.close()
                                        navController.navigate(item.route) {
                                            launchSingleTop = true
                                        }
                                    }
                                },
                                modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                            )
                        }
                    }

                    // Bottom version footer pinned above gesture bar
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                scope.launch {
                                    drawerState.close()
                                    navController.navigate("changelog") {
                                        launchSingleTop = true
                                    }
                                }
                            }
                            .navigationBarsPadding()
                            .padding(horizontal = 24.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "PresentMate v2.2.0.4",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Icon(
                            imageVector = Icons.Filled.NewReleases,
                            contentDescription = "View changelog",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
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
                            onBackClick = { navController.popBackStack() },
                            actions = {
                                if (isHomeScreen) {
                                    val attendanceViewModel: AttendanceViewModel = hiltViewModel()
                                    val streakSnapshot by attendanceViewModel.streakSnapshot.collectAsStateWithLifecycle()
                                    val coinBalance by attendanceViewModel.coinBalance.collectAsStateWithLifecycle()
                                    TopBarStreakActions(
                                        currentStreak = streakSnapshot.currentStreak,
                                        coinBalance = coinBalance,
                                        studiedToday = streakSnapshot.studiedToday,
                                        isFrozen = streakSnapshot.isYesterdayFrozen && !streakSnapshot.studiedToday,
                                        onCoinClick = {
                                            navController.navigate("coins") {
                                                launchSingleTop = true
                                            }
                                        },
                                        onStreakClick = {
                                            navController.navigate("streakInsights") {
                                                launchSingleTop = true
                                            }
                                        }
                                    )
                                }
                            }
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

                NavHost(
                    navController = navController,
                    startDestination = startRoute,
                    modifier = Modifier
                        .padding(innerPadding)
                        .consumeWindowInsets(innerPadding),
                    enterTransition = {
                        val from = initialState.destination.route?.substringBefore("?")
                        val to = targetState.destination.route?.substringBefore("?")
                        if (from in tabRoutes && to in tabRoutes) {
                            fadeIn(animationSpec = tween(180, easing = FastOutSlowInEasing))
                        } else {
                            fadeIn(animationSpec = tween(220, easing = FastOutSlowInEasing)) +
                                scaleIn(animationSpec = tween(220, easing = FastOutSlowInEasing), initialScale = 0.96f) +
                                slideInHorizontally(animationSpec = tween(220, easing = FastOutSlowInEasing)) { it / 16 }
                        }
                    },
                    exitTransition = {
                        val from = initialState.destination.route?.substringBefore("?")
                        val to = targetState.destination.route?.substringBefore("?")
                        if (from in tabRoutes && to in tabRoutes) {
                            fadeOut(animationSpec = tween(180, easing = FastOutSlowInEasing))
                        } else {
                            fadeOut(animationSpec = tween(180, easing = FastOutSlowInEasing)) +
                                scaleOut(animationSpec = tween(180, easing = FastOutSlowInEasing), targetScale = 1.02f)
                        }
                    },
                    popEnterTransition = {
                        fadeIn(animationSpec = tween(200, easing = FastOutSlowInEasing)) +
                            scaleIn(animationSpec = tween(200, easing = FastOutSlowInEasing), initialScale = 0.98f)
                    },
                    popExitTransition = {
                        fadeOut(animationSpec = tween(200, easing = FastOutSlowInEasing)) +
                            slideOutHorizontally(animationSpec = tween(200, easing = FastOutSlowInEasing)) { it / 14 }
                    }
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
                    composable(Screen.Overview.route) { OverviewScreen() }
                    composable("streakInsights") {
                        StreakInsightsScreen(
                            onNavigateToCoins = {
                                navController.navigate("coins") {
                                    launchSingleTop = true
                                }
                            }
                        )
                    }
                    composable("coins") {
                        CoinsScreen(
                            onNavigateToStreaks = {
                                navController.navigate("streakInsights") {
                                    launchSingleTop = true
                                }
                            }
                        )
                    }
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
    val recapLogId by MainActivity.recapLogId
    val isRecapPartial by MainActivity.isRecapPartial
    val showReminder by MainActivity.showReminderDialog
    val showStairActivity by MainActivity.showStairActivityDialog
    val geofenceExitPrompt by MainActivity.geofenceExitPrompt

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

    geofenceExitPrompt?.let { prompt ->
        GeofenceExitDialog(
            prompt = prompt,
            onDismiss = { MainActivity.geofenceExitPrompt.value = null }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppTopBar(
    title: String,
    isHomeScreen: Boolean,
    onMenuClick: () -> Unit,
    onBackClick: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val isVibrant = LocalIsVibrantTheme.current
    TopAppBar(
        title = {
            Text(
                text = title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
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
        },
        actions = actions
    )
}

@Composable
fun AppBottomNavigationBar(navController: NavHostController) {
    val isVibrant = LocalIsVibrantTheme.current
    val haptic = LocalHapticFeedback.current
    NavigationBar(
        containerColor = if (isVibrant) Color(0xD9101538) else NavigationBarDefaults.containerColor
    ) {
        val navBackStackEntry by navController.currentBackStackEntryAsState()
        val currentDestination = navBackStackEntry?.destination

        navItems.forEach { screen ->
            val isSelected = currentDestination?.hierarchy?.any { it.route == screen.route } == true
            NavigationBarItem(
                icon = {
                    Icon(
                        imageVector = if (isSelected) screen.icon else screen.unselectedIcon,
                        contentDescription = screen.label
                    )
                },
                label = { Text(screen.label) },
                selected = isSelected,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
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

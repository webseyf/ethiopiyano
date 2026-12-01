package com.ethiopiyano.research.ui.navigation

import android.content.Intent
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.ethiopiyano.research.AppContainer
import com.ethiopiyano.research.data.local.ResearchSection
import com.ethiopiyano.research.data.local.UserSession
import com.ethiopiyano.research.data.repository.SyncStateSummary
import com.ethiopiyano.research.ui.screens.DocumentEditorScreen
import com.ethiopiyano.research.ui.screens.ResearchLibraryScreen
import com.ethiopiyano.research.ui.screens.SettingsScreen
import kotlinx.coroutines.launch

sealed class BottomTab(val route: String, val label: String, val icon: ImageVector) {
    data object Christian : BottomTab("christian", "Christian", Icons.Outlined.MenuBook)
    data object Islam : BottomTab("islam", "Islam", Icons.Outlined.AutoStories)
    data object Settings : BottomTab("settings", "Settings", Icons.Outlined.Settings)
}

object Routes {
    const val EDITOR = "editor/{documentId}?edit={edit}"
    fun editor(documentId: String, startInEditMode: Boolean = false) =
        "editor/$documentId?edit=$startInEditMode"
}

@Composable
fun EthiopiyanoNavHost(container: AppContainer) {
    val navController = rememberNavController()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    val syncState by container.repository.observeSyncState().collectAsState(initial = SyncStateSummary())
    val session by container.preferences.session.collectAsState(
        initial = UserSession(null, null, null, null, null)
    )

    val tabs = listOf(
        BottomTab.Christian,
        BottomTab.Islam,
        BottomTab.Settings
    )
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val showBottomBar = tabs.any { tab -> currentDestination?.hierarchy?.any { it.route == tab.route } == true }

    fun openNewDocument(section: ResearchSection, folderId: String? = null) {
        scope.launch {
            val doc = container.repository.createDocument(section = section, folderId = folderId)
            navController.navigate(Routes.editor(doc.id, startInEditMode = true))
        }
    }

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(
                    modifier = Modifier.height(62.dp),
                    tonalElevation = 2.dp
                ) {
                    tabs.forEach { tab ->
                        val selected = currentDestination?.hierarchy?.any { it.route == tab.route } == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = tab.label, modifier = Modifier.size(20.dp)) },
                            label = { Text(tab.label, maxLines = 1) }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = BottomTab.Christian.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(BottomTab.Christian.route) {
                ResearchLibraryScreen(
                    section = ResearchSection.CHRISTIAN,
                    repository = container.repository,
                    backupManager = container.backupManager,
                    syncState = syncState,
                    isLoggedIn = session.isLoggedIn,
                    onShareZip = { file, title ->
                        val intent = container.fileStorage.shareFileIntent(file, "application/zip", title)
                        context.startActivity(Intent.createChooser(intent, title))
                    },
                    onOpenDocument = { id -> navController.navigate(Routes.editor(id, startInEditMode = false)) },
                    onCreateDocumentInFolder = { folderId -> openNewDocument(ResearchSection.CHRISTIAN, folderId) },
                    onSyncNow = {
                        if (session.isLoggedIn) {
                            scope.launch { container.repository.syncNow() }
                        } else {
                            navController.navigate(BottomTab.Settings.route)
                        }
                    }
                )
            }

            composable(BottomTab.Islam.route) {
                ResearchLibraryScreen(
                    section = ResearchSection.ISLAM,
                    repository = container.repository,
                    backupManager = container.backupManager,
                    syncState = syncState,
                    isLoggedIn = session.isLoggedIn,
                    onShareZip = { file, title ->
                        val intent = container.fileStorage.shareFileIntent(file, "application/zip", title)
                        context.startActivity(Intent.createChooser(intent, title))
                    },
                    onOpenDocument = { id -> navController.navigate(Routes.editor(id, startInEditMode = false)) },
                    onCreateDocumentInFolder = { folderId -> openNewDocument(ResearchSection.ISLAM, folderId) },
                    onSyncNow = {
                        if (session.isLoggedIn) {
                            scope.launch { container.repository.syncNow() }
                        } else {
                            navController.navigate(BottomTab.Settings.route)
                        }
                    }
                )
            }

            composable(BottomTab.Settings.route) {
                SettingsScreen(
                    preferences = container.preferences,
                    supabaseClient = container.supabaseClient,
                    repository = container.repository,
                    backupManager = container.backupManager,
                    fileStorage = container.fileStorage,
                    syncState = syncState
                )
            }

            composable(
                route = Routes.EDITOR,
                arguments = listOf(
                    navArgument("documentId") { type = NavType.StringType },
                    navArgument("edit") {
                        type = NavType.BoolType
                        defaultValue = false
                    }
                )
            ) { backStackEntry ->
                val docId = backStackEntry.arguments?.getString("documentId") ?: return@composable
                val startInEdit = backStackEntry.arguments?.getBoolean("edit") ?: false
                DocumentEditorScreen(
                    documentId = docId,
                    initialEditMode = startInEdit,
                    repository = container.repository,
                    fileStorage = container.fileStorage,
                    pdfExporter = container.pdfExporter,
                    onBack = { navController.popBackStack() }
                )
            }
        }
    }
}

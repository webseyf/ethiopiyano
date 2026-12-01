package com.ethiopiyano.research.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.ethiopiyano.research.BuildConfig
import com.ethiopiyano.research.data.local.*
import com.ethiopiyano.research.data.remote.SupabaseClient
import com.ethiopiyano.research.data.repository.ResearchRepository
import com.ethiopiyano.research.data.repository.SyncStateSummary
import com.ethiopiyano.research.export.BackupManager
import com.ethiopiyano.research.sync.SyncScheduler
import com.ethiopiyano.research.ui.components.formatTimestamp
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    preferences: PreferencesManager,
    supabaseClient: SupabaseClient,
    repository: ResearchRepository,
    backupManager: BackupManager,
    fileStorage: FileStorageManager,
    syncState: SyncStateSummary
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val session by preferences.session.collectAsState(
        initial = UserSession(null, null, null, null, null)
    )
    val themeMode by preferences.themeMode.collectAsState(initial = ThemeMode.SYSTEM)
    val autoSync by preferences.autoSyncEnabled.collectAsState(initial = true)
    val storageStats = remember { mutableStateOf(fileStorage.calculateStorageStats()) }

    var showAuthDialog by remember { mutableStateOf<String?>(null) }

    val restoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val res = backupManager.restoreBackupFromUri(uri)
                res.onSuccess { count ->
                    storageStats.value = fileStorage.calculateStorageStats()
                    Toast.makeText(context, "Restored $count document(s)", Toast.LENGTH_LONG).show()
                }.onFailure { err ->
                    Toast.makeText(context, "Restore failed: ${err.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .padding(horizontal = 14.dp)
            ) {
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            // Account Section (Supabase Auth)
            item {
                SettingsCard(title = "Account (Supabase)") {
                    if (session.isLoggedIn) {
                        Text(
                            text = session.userName ?: "Researcher",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = session.userEmail.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(onClick = {
                            scope.launch {
                                session.accessToken?.let { supabaseClient.signOut(it) }
                                preferences.clearAuth()
                                Toast.makeText(context, "Logged out", Toast.LENGTH_SHORT).show()
                            }
                        }) {
                            Icon(Icons.AutoMirrored.Outlined.Logout, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Logout")
                        }
                    } else {
                        Text(
                            text = "Sign in with your Supabase account to sync your Christian and Islam research across devices.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { showAuthDialog = "login" }) { Text("Login") }
                            OutlinedButton(onClick = { showAuthDialog = "register" }) { Text("Register") }
                            TextButton(onClick = { showAuthDialog = "forgot" }) { Text("Recover") }
                        }
                    }
                }
            }

            // Theme Selection
            item {
                SettingsCard(title = "Appearance") {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = themeMode == mode,
                                onClick = { scope.launch { preferences.setThemeMode(mode) } },
                                label = { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }) }
                            )
                        }
                    }
                }
            }

            // Synchronization
            item {
                SettingsCard(title = "Synchronization") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Auto-sync when online", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                text = if (syncState.lastSyncAt > 0) {
                                    "Last synced: ${formatTimestamp(syncState.lastSyncAt)}"
                                } else {
                                    "Not synced yet"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = autoSync,
                            onCheckedChange = { enabled ->
                                scope.launch {
                                    preferences.setAutoSync(enabled)
                                    if (enabled) SyncScheduler.schedulePeriodic(context)
                                    else SyncScheduler.cancelPeriodic(context)
                                }
                            }
                        )
                    }

                    if (!syncState.lastError.isNullOrBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Sync note: ${syncState.lastError}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                    Button(
                        enabled = session.isLoggedIn && !syncState.isSyncing,
                        onClick = {
                            scope.launch {
                                val res = repository.syncNow()
                                res.onSuccess {
                                    Toast.makeText(context, "Synchronization complete", Toast.LENGTH_SHORT).show()
                                }.onFailure { err ->
                                    Toast.makeText(context, "Sync failed: ${err.message}", Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    ) {
                        Icon(Icons.Outlined.Sync, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (syncState.isSyncing) "Syncing..." else "Sync Now")
                    }
                }
            }

            // Backup & Restore
            item {
                SettingsCard(title = "Backup & Restore") {
                    Text(
                        text = "Full backup includes all Christian & Islam documents, folder hierarchy, tags, images, and attachments.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            scope.launch {
                                val zip = backupManager.createFullBackupZip()
                                storageStats.value = fileStorage.calculateStorageStats()
                                val intent = fileStorage.shareFileIntent(zip, "application/zip", "Ethiopiyano Backup")
                                context.startActivity(Intent.createChooser(intent, "Save or Share Backup"))
                            }
                        }) {
                            Icon(Icons.Outlined.Backup, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Create Backup")
                        }
                        OutlinedButton(onClick = {
                            restoreLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
                        }) {
                            Icon(Icons.Outlined.Restore, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Restore")
                        }
                    }
                }
            }

            // Storage Information
            item {
                val stats = storageStats.value
                SettingsCard(title = "Storage") {
                    Text("Database: ${formatSize(stats.databaseBytes)}", style = MaterialTheme.typography.bodyMedium)
                    Text("Images & Attachments: ${formatSize(stats.attachmentsBytes)}", style = MaterialTheme.typography.bodyMedium)
                    Text("Exports & Backups: ${formatSize(stats.exportsBytes + stats.backupsBytes)}", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Total Used: ${formatSize(stats.totalBytes)}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            // About
            item {
                SettingsCard(title = "About") {
                    Text("Ethiopiyano v${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Personal Christian & Islamic Research Library. Offline-first with Supabase cloud synchronization.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    showAuthDialog?.let { mode ->
        var name by remember { mutableStateOf("") }
        var email by remember { mutableStateOf("") }
        var password by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        var errorMsg by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { if (!busy) showAuthDialog = null },
            title = {
                Text(
                    when (mode) {
                        "register" -> "Create Account"
                        "forgot" -> "Password Recovery"
                        else -> "Login"
                    }
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (mode == "register") {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            label = { Text("Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it },
                        label = { Text("Email") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (mode != "forgot") {
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("Password") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (!errorMsg.isNullOrBlank()) {
                        Text(errorMsg!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !busy && email.isNotBlank() && (mode == "forgot" || password.isNotBlank()),
                    onClick = {
                        busy = true
                        errorMsg = null
                        scope.launch {
                            when (mode) {
                                "register" -> {
                                    supabaseClient.signUp(name.ifBlank { "Researcher" }, email.trim(), password)
                                        .onSuccess { auth ->
                                            val token = auth.accessToken
                                            val uid = auth.user?.id
                                            if (!token.isNullOrBlank() && !uid.isNullOrBlank()) {
                                                preferences.saveAuth(token, auth.refreshToken, uid, name.ifBlank { "Researcher" }, email.trim())
                                                showAuthDialog = null
                                                repository.syncNow()
                                            } else {
                                                Toast.makeText(context, "Account created. Please login.", Toast.LENGTH_LONG).show()
                                                showAuthDialog = "login"
                                            }
                                        }
                                        .onFailure { errorMsg = it.message }
                                }
                                "forgot" -> {
                                    supabaseClient.recoverPassword(email.trim())
                                        .onSuccess {
                                            Toast.makeText(context, "Recovery email sent.", Toast.LENGTH_LONG).show()
                                            showAuthDialog = null
                                        }
                                        .onFailure { errorMsg = it.message }
                                }
                                else -> {
                                    supabaseClient.signIn(email.trim(), password)
                                        .onSuccess { auth ->
                                            val token = auth.accessToken
                                            val uid = auth.user?.id
                                            if (!token.isNullOrBlank() && !uid.isNullOrBlank()) {
                                                preferences.saveAuth(token, auth.refreshToken, uid, null, auth.user.email ?: email.trim())
                                                showAuthDialog = null
                                                repository.syncNow()
                                            } else {
                                                errorMsg = "Sign-in returned an empty session"
                                            }
                                        }
                                        .onFailure { errorMsg = it.message }
                                }
                            }
                            busy = false
                        }
                    }
                ) {
                    Text(if (busy) "Please wait..." else "Submit")
                }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { showAuthDialog = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

private fun formatSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return "%.1f KB".format(kb)
    val mb = kb / 1024.0
    return "%.2f MB".format(mb)
}

package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.SavedCredentialEntity
import com.example.data.local.UserscriptEntity
import com.example.ui.theme.JetBrainsMonoFontFamily

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PasswordManagerScreen(
    credentials: List<SavedCredentialEntity>,
    currentHost: String?,
    currentUrl: String?,
    onSaveCredential: (SavedCredentialEntity) -> Unit,
    onDeleteCredential: (Long) -> Unit,
    onAutofillCredential: (SavedCredentialEntity) -> Unit,
    onMessage: (String) -> Unit,
    onExportPasswords: () -> Unit = {},
    onImportPasswords: () -> Unit = {},
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    var editing by remember { mutableStateOf<SavedCredentialEntity?>(null) }
    var showDialog by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<SavedCredentialEntity?>(null) }
    var searchQuery by remember { mutableStateOf("") }

    val cleanCurrentHost = remember(currentHost) {
        currentHost?.lowercase()?.removePrefix("www.")?.takeIf { it.isNotBlank() }
    }

    val filteredCredentials = remember(credentials, searchQuery, cleanCurrentHost) {
        val matchingQuery = if (searchQuery.isBlank()) {
            credentials
        } else {
            val q = searchQuery.trim()
            credentials.filter {
                it.host.contains(q, ignoreCase = true) ||
                    it.username.contains(q, ignoreCase = true)
            }
        }
        if (cleanCurrentHost == null) {
            matchingQuery
        } else {
            matchingQuery.sortedByDescending { cred ->
                val h = cred.host.lowercase().removePrefix("www.")
                h == cleanCurrentHost || cleanCurrentHost.endsWith(".$h") || h.endsWith(".$cleanCurrentHost")
            }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("passwords_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                },
                title = { Text("Password Manager", style = MaterialTheme.typography.titleLarge) },
                actions = {
                    IconButton(
                        onClick = onImportPasswords,
                        modifier = Modifier.testTag("import_passwords_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FileDownload,
                            contentDescription = "Import passwords"
                        )
                    }
                    if (credentials.isNotEmpty()) {
                        IconButton(
                            onClick = onExportPasswords,
                            modifier = Modifier.testTag("export_passwords_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FileUpload,
                                contentDescription = "Export passwords"
                            )
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    editing = SavedCredentialEntity(
                        host = cleanCurrentHost ?: "",
                        url = currentUrl ?: "",
                        username = "",
                        password = ""
                    )
                    showDialog = true
                },
                modifier = Modifier
                    .navigationBarsPadding()
                    .testTag("add_password_fab")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Add password")
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (credentials.isEmpty()) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Key,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(48.dp)
                    )
                    Text("No saved logins", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "When you log into a website, AA browse offers to save your username and password so you can edit, delete, or autofill anytime.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 840.dp)
                        .align(Alignment.TopCenter)
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                                }
                            }
                        },
                        placeholder = { Text("Search saved sites or usernames...") },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                            .testTag("password_search_input")
                    )

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 88.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(filteredCredentials, key = { it.id }) { cred ->
                            var revealed by remember(cred.id) { mutableStateOf(false) }
                            val credHost = cred.host.lowercase().removePrefix("www.")
                            val matchesActiveSite = cleanCurrentHost != null && (
                                credHost == cleanCurrentHost ||
                                    cleanCurrentHost.endsWith(".$credHost") ||
                                    credHost.endsWith(".$cleanCurrentHost")
                                )

                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(
                                    width = if (matchesActiveSite) 1.5.dp else 1.dp,
                                    color = if (matchesActiveSite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("credential_card_${cred.id}")
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = cred.host.ifBlank { "Saved Login" },
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                if (matchesActiveSite) {
                                                    Surface(
                                                        color = MaterialTheme.colorScheme.primaryContainer,
                                                        shape = RoundedCornerShape(6.dp)
                                                    ) {
                                                        Text(
                                                            text = "This site",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            Text(
                                                text = cred.username,
                                                style = MaterialTheme.typography.bodyMedium
                                            )
                                            Text(
                                                text = if (revealed) cred.password else "••••••••••••",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontFamily = JetBrainsMonoFontFamily,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Row {
                                            IconButton(onClick = { revealed = !revealed }) {
                                                Icon(
                                                    imageVector = if (revealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                                    contentDescription = "Reveal password"
                                                )
                                            }
                                            IconButton(
                                                onClick = {
                                                    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                    cb.setPrimaryClip(ClipData.newPlainText("Password", cred.password))
                                                    onMessage("Password copied")
                                                }
                                            ) {
                                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy password")
                                            }
                                            IconButton(
                                                onClick = { editing = cred; showDialog = true },
                                                modifier = Modifier.testTag("edit_credential_${cred.id}")
                                            ) {
                                                Icon(Icons.Rounded.Edit, contentDescription = "Edit")
                                            }
                                            IconButton(
                                                onClick = { deleteTarget = cred },
                                                modifier = Modifier.testTag("delete_credential_${cred.id}")
                                            ) {
                                                Icon(
                                                    Icons.Rounded.DeleteOutline,
                                                    contentDescription = "Delete",
                                                    tint = MaterialTheme.colorScheme.error
                                                )
                                            }
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = { onAutofillCredential(cred) },
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            Icon(Icons.AutoMirrored.Rounded.Login, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Text("  Autofill on Page")
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                cb.setPrimaryClip(ClipData.newPlainText("Username", cred.username))
                                                onMessage("Username copied")
                                            },
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            Text("Copy User")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDialog && editing != null) {
        var host by remember(editing) { mutableStateOf(editing!!.host) }
        var user by remember(editing) { mutableStateOf(editing!!.username) }
        var pass by remember(editing) { mutableStateOf(editing!!.password) }
        var showPasswordInDialog by remember(editing) { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text(if (editing!!.id == 0L) "Add Login" else "Edit Login") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it },
                        singleLine = true,
                        label = { Text("Website host") },
                        placeholder = { Text("github.com") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("cred_host_input")
                    )
                    OutlinedTextField(
                        value = user,
                        onValueChange = { user = it },
                        singleLine = true,
                        label = { Text("Username / Email") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("cred_user_input")
                    )
                    OutlinedTextField(
                        value = pass,
                        onValueChange = { pass = it },
                        singleLine = true,
                        visualTransformation = if (showPasswordInDialog) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showPasswordInDialog = !showPasswordInDialog }) {
                                Icon(
                                    imageVector = if (showPasswordInDialog) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = "Toggle password visibility"
                                )
                            }
                        },
                        label = { Text("Password") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("cred_pass_input")
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (user.isNotBlank() && pass.isNotBlank()) {
                            onSaveCredential(
                                editing!!.copy(
                                    host = host.trim().lowercase().removePrefix("www."),
                                    username = user.trim(),
                                    password = pass,
                                    updatedAt = System.currentTimeMillis()
                                )
                            )
                            showDialog = false
                            onMessage(if (editing!!.id == 0L) "Login saved" else "Login updated")
                        }
                    },
                    enabled = user.isNotBlank() && pass.isNotBlank(),
                    modifier = Modifier.testTag("cred_save_button")
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showDialog = false }) { Text("Cancel") }
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete Saved Login?") },
            text = {
                Text("Remove saved login for \"${target.username}\" on ${target.host.ifBlank { "this site" }}?")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteCredential(target.id)
                        deleteTarget = null
                        onMessage("Deleted saved login")
                    },
                    modifier = Modifier.testTag("confirm_delete_credential_button")
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UserscriptsScreen(
    userscripts: List<UserscriptEntity>,
    onSaveUserscript: (UserscriptEntity) -> Unit,
    onDeleteUserscript: (Long) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    var editing by remember { mutableStateOf<UserscriptEntity?>(null) }
    var showDialog by remember { mutableStateOf(false) }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                },
                title = { Text("Userscripts", style = MaterialTheme.typography.titleLarge) }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    editing = UserscriptEntity(
                        name = "",
                        urlPattern = "*",
                        scriptCode = "(function() {\n  // Runs on matching pages\n})();",
                        enabled = true
                    )
                    showDialog = true
                },
                modifier = Modifier.navigationBarsPadding()
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "New userscript")
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (userscripts.isEmpty()) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Code,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(48.dp)
                    )
                    Text("No userscripts installed", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Add custom JavaScript snippets that execute automatically on matching URLs.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = {
                            onSaveUserscript(
                                UserscriptEntity(
                                    name = "Enable Text Selection",
                                    urlPattern = "*",
                                    scriptCode = "document.body.style.userSelect='text';",
                                    enabled = true
                                )
                            )
                        }
                    ) {
                        Text("Add Sample Userscript")
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 840.dp)
                        .align(Alignment.TopCenter),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(userscripts, key = { it.id }) { script ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = script.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Match: ${script.urlPattern}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = script.scriptCode,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Switch(
                                    checked = script.enabled,
                                    onCheckedChange = {
                                        onSaveUserscript(script.copy(enabled = it))
                                    }
                                )
                                IconButton(onClick = { editing = script; showDialog = true }) {
                                    Icon(Icons.Rounded.Edit, contentDescription = "Edit script")
                                }
                                IconButton(onClick = { onDeleteUserscript(script.id) }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete script")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDialog && editing != null) {
        var name by remember(editing) { mutableStateOf(editing!!.name) }
        var pattern by remember(editing) { mutableStateOf(editing!!.urlPattern) }
        var code by remember(editing) { mutableStateOf(editing!!.scriptCode) }
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text(if (editing!!.id == 0L) "New Userscript" else "Edit Userscript") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        singleLine = true,
                        label = { Text("Script name") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = pattern,
                        onValueChange = { pattern = it },
                        singleLine = true,
                        label = { Text("URL pattern (* wildcard)") },
                        placeholder = { Text("*example.com*") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = code,
                        onValueChange = { code = it },
                        minLines = 4,
                        maxLines = 8,
                        label = { Text("JavaScript code") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (name.isNotBlank() && code.isNotBlank()) {
                            onSaveUserscript(
                                editing!!.copy(
                                    name = name.trim(),
                                    urlPattern = pattern.trim().ifBlank { "*" },
                                    scriptCode = code
                                )
                            )
                            showDialog = false
                        }
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showDialog = false }) { Text("Cancel") }
            }
        )
    }
}

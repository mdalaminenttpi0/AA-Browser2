package com.example.ui.components

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.webkit.WebViewCompat
import com.example.BuildConfig
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.browser.DnsLookupResult
import com.example.browser.DnsResolver
import com.example.browser.TtsUiState
import com.example.data.prefs.BrowserIconEffect
import com.example.data.prefs.DnsProvider
import com.example.ui.theme.LocalBrowserColors
import kotlinx.coroutines.launch

@Composable
fun CustomDnsDialog(
    currentProvider: DnsProvider,
    currentCustomUrl: String,
    currentHost: String?,
    onSaveDns: (DnsProvider, String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf(currentProvider) }
    var customUrl by remember { mutableStateOf(currentCustomUrl) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<DnsLookupResult?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Dns, contentDescription = null) },
        title = { Text("Connect Custom DNS") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DnsProvider.entries.forEach { provider ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { selected = provider; testResult = null }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = selected == provider, onClick = { selected = provider; testResult = null })
                        Column {
                            Text(provider.label, style = MaterialTheme.typography.titleSmall)
                            Text(
                                provider.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (selected == DnsProvider.CUSTOM) {
                    OutlinedTextField(
                        value = customUrl,
                        onValueChange = { customUrl = it },
                        singleLine = true,
                        label = { Text("DoH JSON Endpoint") },
                        placeholder = { Text("https://dns.example.com/dns-query") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            testing = true
                            scope.launch {
                                testResult = DnsResolver.testLookup(
                                    provider = selected,
                                    customUrl = customUrl,
                                    hostToQuery = currentHost?.takeIf { it != "AA browse" } ?: "example.com"
                                )
                                testing = false
                            }
                        },
                        enabled = !testing
                    ) {
                        if (testing) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text("Test DoH")
                    }
                    TextButton(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS))
                            }
                        }
                    ) {
                        Text("System Private DNS")
                    }
                }

                testResult?.let { res ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            if (res.error != null) {
                                Text(res.error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                            } else {
                                Text(
                                    text = "${res.host} (${res.latencyMs} ms)",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = res.resolvedIps.joinToString(", ").ifBlank { "No A records" },
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSaveDns(selected, customUrl)
                    onDismiss()
                }
            ) { Text("Connect") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun TranslatePageDialog(
    onSelectLanguage: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val languages = remember {
        listOf(
            "English" to "en",
            "Bengali" to "bn",
            "Hindi" to "hi",
            "Spanish" to "es",
            "Arabic" to "ar",
            "French" to "fr",
            "German" to "de",
            "Portuguese" to "pt",
            "Japanese" to "ja",
            "Chinese (Simplified)" to "zh-CN"
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Translate, contentDescription = null) },
        title = { Text("Translate Page To") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                languages.forEach { (name, code) ->
                    Surface(
                        onClick = { onSelectLanguage(code); onDismiss() },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = name,
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun ImportCookiesDialog(
    host: String,
    onImport: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var cookieInput by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Import Cookies") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Paste cookies (e.g. session=abc123; token=xyz) for $host:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = cookieInput,
                    onValueChange = { cookieInput = it },
                    minLines = 3,
                    maxLines = 6,
                    placeholder = { Text("key=value; another_key=value") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (cookieInput.isNotBlank()) {
                        onImport(cookieInput)
                        onDismiss()
                    }
                }
            ) { Text("Import & Reload") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun AboutBrowserDialog(
    totalAdsBlocked: Long,
    iconEffect: BrowserIconEffect = BrowserIconEffect.NORMAL,
    onDismiss: () -> Unit
) {
    val semantic = LocalBrowserColors.current
    val context = LocalContext.current
    val webViewVersion = remember(context) {
        WebViewCompat.getCurrentWebViewPackage(context)?.versionName ?: "System WebView"
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            AABrowseBrandMark(
                effect = iconEffect,
                size = 48.dp
            )
        },
        title = { Text("AA browse") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    text = "WebView Engine: Chromium $webViewVersion • Android ${Build.VERSION.RELEASE}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "A modern, privacy-first mobile browser featuring multi-tab management, WebAuthn passkeys, BFCache instant back-forward navigation, Cloudflare challenge compatibility, network & cosmetic ad blocking, live HTML Preview, Word/PDF document reader, Torch QR scanner, download resume/rename, and Theme Studio.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Lifetime ads & trackers blocked: $totalAdsBlocked",
                    style = MaterialTheme.typography.labelLarge,
                    color = semantic.shieldGreen
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@Composable
fun TtsMiniPlayerBar(
    state: TtsUiState,
    onCycleRate: () -> Unit,
    onStop: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 4.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.RecordVoiceOver,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Reading Aloud",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    text = state.title,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            TextButton(onClick = onCycleRate) {
                Text("${state.speechRate}x")
            }
            IconButton(onClick = onStop) {
                Icon(
                    imageVector = Icons.Rounded.Stop,
                    contentDescription = "Stop reading aloud",
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
    }
}

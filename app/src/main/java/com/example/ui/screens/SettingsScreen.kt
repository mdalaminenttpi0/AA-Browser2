package com.example.ui.screens

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.prefs.BrowserIconEffect
import com.example.data.prefs.BrowserSettings
import com.example.data.prefs.SearchEngine
import com.example.data.prefs.ThemeMode
import androidx.compose.ui.graphics.Color
import com.example.ui.components.BrowserIconEffectPickerRow
import com.example.ui.theme.LocalBrowserColors
import com.example.ui.theme.threeDSurface

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: BrowserSettings,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetSearchEngine: (SearchEngine) -> Unit,
    onSetAdBlockEnabled: (Boolean) -> Unit,
    onSetCosmeticFilterEnabled: (Boolean) -> Unit,
    onSetJavaScriptEnabled: (Boolean) -> Unit,
    onSetForceDarkWebContent: (Boolean) -> Unit,
    onSetDesktopModeDefault: (Boolean) -> Unit,
    onRemoveAllowlistHost: (String) -> Unit,
    onClearAllBrowsingData: () -> Unit,
    onOpenThemeStudio: () -> Unit,
    onSetBottomAddressBar: (Boolean) -> Unit,
    onSetSingleLineToolbar: (Boolean) -> Unit,
    onSetShowNavBack: (Boolean) -> Unit,
    onSetShowNavForward: (Boolean) -> Unit,
    onSetShowNavHome: (Boolean) -> Unit,
    onSetShowNavDownload: (Boolean) -> Unit,
    onSetIconEffect: (BrowserIconEffect) -> Unit,
    onExportBackup: () -> Unit = {},
    onImportBackup: () -> Unit = {},
    onOpenEqualizerStudio: () -> Unit = {},
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    var showClearDialog by remember { mutableStateOf(false) }
    val semantic = LocalBrowserColors.current
    val context = androidx.compose.ui.platform.LocalContext.current
    var isDefaultBrowser by remember { mutableStateOf(checkIsDefaultBrowser(context)) }
    val defaultBrowserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        isDefaultBrowser = checkIsDefaultBrowser(context)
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
                        modifier = Modifier.testTag("settings_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                },
                title = {
                    Text(
                        text = stringResource(R.string.settings_title),
                        style = MaterialTheme.typography.titleLarge
                    )
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 840.dp)
                    .align(Alignment.TopCenter),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Appearance Card
                item {
                    SettingsSectionCard(title = "Appearance & Dark Mode") {
                        Text(
                            text = "App Theme",
                            style = MaterialTheme.typography.titleSmall
                        )
                        SingleChoiceSegmentedButtonRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                        ) {
                            ThemeMode.entries.forEachIndexed { index, mode ->
                                SegmentedButton(
                                    selected = settings.themeMode == mode,
                                    onClick = { onSetThemeMode(mode) },
                                    shape = SegmentedButtonDefaults.itemShape(
                                        index = index,
                                        count = ThemeMode.entries.size
                                    ),
                                    modifier = Modifier.testTag("theme_mode_${mode.name.lowercase()}")
                                ) {
                                    Text(mode.label)
                                }
                            }
                        }

                        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                        SettingsSwitchRow(
                            title = "Dark Web Pages",
                            subtitle = "Automatically adapt web pages in dark mode (Android 13+)",
                            checked = settings.forceDarkWebContent,
                            onCheckedChange = onSetForceDarkWebContent,
                            testTag = "switch_dark_web_pages"
                        )

                        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                        Text(
                            text = "Address & Navigation Bar",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "Place Home, Back, Forward & Download with the address bar at Top or Bottom",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                        SingleChoiceSegmentedButtonRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                        ) {
                            listOf(false to "Top", true to "Bottom").forEachIndexed { index, (isBottom, label) ->
                                SegmentedButton(
                                    selected = settings.bottomAddressBar == isBottom,
                                    onClick = { onSetBottomAddressBar(isBottom) },
                                    shape = SegmentedButtonDefaults.itemShape(index = index, count = 2),
                                    modifier = Modifier.testTag("settings_toolbar_${label.lowercase()}")
                                ) {
                                    Text(label)
                                }
                            }
                        }

                        SingleChoiceSegmentedButtonRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                        ) {
                            listOf(true to "One Line", false to "Two Rows").forEachIndexed { index, (singleLine, label) ->
                                SegmentedButton(
                                    selected = settings.singleLineToolbar == singleLine,
                                    onClick = { onSetSingleLineToolbar(singleLine) },
                                    shape = SegmentedButtonDefaults.itemShape(index = index, count = 2),
                                    modifier = Modifier.testTag("settings_toolbar_layout_${if (singleLine) "single" else "two"}")
                                ) {
                                    Text(label)
                                }
                            }
                        }

                        Text(
                            text = "Toolbar Buttons",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 10.dp, bottom = 4.dp)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = settings.showNavBack,
                                onClick = { onSetShowNavBack(!settings.showNavBack) },
                                label = { Text("Back") },
                                leadingIcon = {
                                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_nav_chip_back")
                            )
                            FilterChip(
                                selected = settings.showNavForward,
                                onClick = { onSetShowNavForward(!settings.showNavForward) },
                                label = { Text("Forward") },
                                leadingIcon = {
                                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_nav_chip_forward")
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = settings.showNavHome,
                                onClick = { onSetShowNavHome(!settings.showNavHome) },
                                label = { Text("Home") },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Home, contentDescription = null)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_nav_chip_home")
                            )
                            FilterChip(
                                selected = settings.showNavDownload,
                                onClick = { onSetShowNavDownload(!settings.showNavDownload) },
                                label = { Text("Download") },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Download, contentDescription = null)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_nav_chip_download")
                            )
                        }

                        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                        Text(
                            text = "App Icon & Animation",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "${settings.iconEffect.label} — ${settings.iconEffect.subtitle}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp, bottom = 8.dp)
                        )
                        BrowserIconEffectPickerRow(
                            currentEffect = settings.iconEffect,
                            onSelect = onSetIconEffect
                        )

                        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                        Surface(
                            onClick = onOpenThemeStudio,
                            shape = RoundedCornerShape(14.dp),
                            color = Color.Transparent,
                            modifier = Modifier
                                .fillMaxWidth()
                                .threeDSurface(
                                    cornerRadius = 14.dp,
                                    baseColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                                    isPressedOrSelected = true,
                                    extrudeDp = 3.5.dp
                                )
                                .testTag("open_theme_studio_from_settings")
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Palette,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Open Theme Studio",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "${settings.themeAccent.label} • ${settings.wallpaperStyle.label} • ${settings.textStyleOption.label}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(top = 10.dp))

                        Surface(
                            onClick = onOpenEqualizerStudio,
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("open_equalizer_from_settings")
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.GraphicEq,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Equalizer & 3D Surround Sound",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    val eqStatus = if (settings.audioEffectConfig.enabled) {
                                        "Active • ${settings.audioEffectConfig.bandCount.title} • ${settings.audioEffectConfig.activeSpeakerCount()}/8 Speakers"
                                    } else {
                                        "Tap to configure 8/16/20-band EQ & 30+ presets"
                                    }
                                    Text(
                                        text = eqStatus,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary
                                )
                            }
                        }
                    }
                }

                // Ad & Tracker Blocker Card
                item {
                    SettingsSectionCard(title = "Privacy Shield (Ad Blocker)") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = semantic.shieldGreen
                            )
                            Text(
                                text = "${settings.totalAdsBlocked} total ads & trackers blocked",
                                style = MaterialTheme.typography.titleSmall,
                                color = semantic.shieldGreen,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        SettingsSwitchRow(
                            title = "Block Ads & Trackers",
                            subtitle = "Intercept known ad servers, analytics pixels, and popups",
                            checked = settings.adBlockEnabled,
                            onCheckedChange = onSetAdBlockEnabled,
                            testTag = "switch_ad_blocker"
                        )

                        HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                        SettingsSwitchRow(
                            title = "Cosmetic Element Filtering",
                            subtitle = "Hide empty ad containers and sponsored banners on pages",
                            checked = settings.cosmeticFilterEnabled,
                            onCheckedChange = onSetCosmeticFilterEnabled,
                            testTag = "switch_cosmetic_filter"
                        )

                        if (settings.allowlistedHosts.isNotEmpty()) {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
                            Text(
                                text = "Paused Sites (Allowlist)",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                settings.allowlistedHosts.take(6).forEach { host ->
                                    FilterChip(
                                        selected = true,
                                        onClick = { onRemoveAllowlistHost(host) },
                                        label = { Text(host) },
                                        trailingIcon = {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = "Remove $host"
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // Search & Engine Card
                item {
                    SettingsSectionCard(title = "Search & Engine") {
                        Text(
                            text = "Default Search Engine",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SearchEngine.entries.take(2).forEach { engine ->
                                FilterChip(
                                    selected = settings.searchEngine == engine,
                                    onClick = { onSetSearchEngine(engine) },
                                    label = { Text(engine.label) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SearchEngine.entries.drop(2).forEach { engine ->
                                FilterChip(
                                    selected = settings.searchEngine == engine,
                                    onClick = { onSetSearchEngine(engine) },
                                    label = { Text(engine.label) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                        SettingsSwitchRow(
                            title = "Enable JavaScript",
                            subtitle = "Required by most interactive websites",
                            checked = settings.javaScriptEnabled,
                            onCheckedChange = onSetJavaScriptEnabled,
                            testTag = "switch_javascript"
                        )

                        HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                        SettingsSwitchRow(
                            title = "Desktop Mode by Default",
                            subtitle = "Open websites in Desktop Mode (turn off for Mobile Mode)",
                            checked = settings.desktopModeDefault,
                            onCheckedChange = onSetDesktopModeDefault,
                            testTag = "switch_desktop_default"
                        )
                    }
                }

                // Default Browser & External Links Card
                item {
                    SettingsSectionCard(title = "Default Browser & External Links") {
                        Surface(
                            onClick = {
                                launchDefaultBrowserSettings(context, defaultBrowserLauncher::launch)
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = if (isDefaultBrowser) {
                                semantic.shieldGreen.copy(alpha = 0.14f)
                            } else {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_default_browser_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.OpenInBrowser,
                                    contentDescription = null,
                                    tint = if (isDefaultBrowser) semantic.shieldGreen else MaterialTheme.colorScheme.primary
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (isDefaultBrowser) "AA browse is Default Browser" else "Set as Default Browser",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Open links clicked in other apps directly with AA browse",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // Browsing Data & Backup Card
                item {
                    SettingsSectionCard(title = "Data & Storage") {
                        Surface(
                            onClick = onExportBackup,
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_export_backup_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Backup,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Export Backup",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Save Bookmarks, Speed Dial, Passwords, Rules & Settings (.json)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(top = 10.dp))

                        Surface(
                            onClick = onImportBackup,
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("settings_import_backup_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Restore,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Import / Restore Backup",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Restore AA browse (.json), Chrome bookmarks (.html), or passwords (.csv)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary
                                )
                            }
                        }

                        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                        Surface(
                            onClick = { showClearDialog = true },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("clear_browsing_data_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteForever,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error
                                )
                                Column {
                                    Text(
                                        text = "Clear Browsing Data",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                    Text(
                                        text = "Clears cached pages, cookies, and browsing history",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Clear Browsing Data?") },
            text = {
                Text("This will remove your browsing history, cookies, and cached web files. Your bookmarks and downloaded files will stay intact.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onClearAllBrowsingData()
                        showClearDialog = false
                    },
                    modifier = Modifier.testTag("confirm_clear_data_button")
                ) {
                    Text("Clear All", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    val cornerDp = LocalBrowserColors.current.cardCornerDp.dp
    Surface(
        shape = RoundedCornerShape(cornerDp),
        color = Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .threeDSurface(
                cornerRadius = cornerDp,
                baseColor = MaterialTheme.colorScheme.surface,
                extrudeDp = 4.dp,
                shadowDp = 6.dp
            )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title.uppercase(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 12.dp)
            )
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

private fun checkIsDefaultBrowser(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val rm = context.getSystemService(RoleManager::class.java)
        if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_BROWSER)) {
            return rm.isRoleHeld(RoleManager.ROLE_BROWSER)
        }
    }
    val resolve = context.packageManager.resolveActivity(
        Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")),
        PackageManager.MATCH_DEFAULT_ONLY
    )
    return resolve?.activityInfo?.packageName == context.packageName
}

private fun launchDefaultBrowserSettings(context: Context, launchForResult: (Intent) -> Unit) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val rm = context.getSystemService(RoleManager::class.java)
        if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_BROWSER) && !rm.isRoleHeld(RoleManager.ROLE_BROWSER)) {
            runCatching {
                launchForResult(rm.createRequestRoleIntent(RoleManager.ROLE_BROWSER))
                return
            }
        }
    }
    val fallback = Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching {
        context.startActivity(fallback)
    }
}

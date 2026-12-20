package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.prefs.AnimationStyle
import com.example.data.prefs.BrowserIconEffect
import com.example.data.prefs.BrowserSettings
import com.example.data.prefs.CornerStyle
import com.example.data.prefs.TextStyleOption
import com.example.data.prefs.ThemeAccent
import com.example.data.prefs.ThemeMode
import com.example.data.prefs.WallpaperStyle
import com.example.ui.theme.LocalBrowserColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemeStudioScreen(
    settings: BrowserSettings,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetOledBlackMode: (Boolean) -> Unit,
    onSetThemeAccent: (ThemeAccent) -> Unit,
    onSetCustomAccentArgb: (Long) -> Unit,
    onSetWallpaperStyle: (WallpaperStyle) -> Unit,
    onPickCustomWallpaperUri: (Uri) -> Unit,
    onSetWallpaperDim: (Float) -> Unit,
    onSetWallpaperBlur: (Float) -> Unit,
    onSetAnimatedWallpaper: (Boolean) -> Unit,
    onSetAnimationStyle: (AnimationStyle) -> Unit,
    onSetIconEffect: (BrowserIconEffect) -> Unit,
    onSetUiTextScale: (Float) -> Unit,
    onSetWebTextZoom: (Int) -> Unit,
    onSetTextStyleOption: (TextStyleOption) -> Unit,
    onSetCornerStyle: (CornerStyle) -> Unit,
    onSetSurfaceOpacity: (Float) -> Unit,
    onSetBottomAddressBar: (Boolean) -> Unit,
    onSetSingleLineToolbar: (Boolean) -> Unit,
    onSetShowNavBack: (Boolean) -> Unit,
    onSetShowNavForward: (Boolean) -> Unit,
    onSetShowNavHome: (Boolean) -> Unit,
    onSetShowNavDownload: (Boolean) -> Unit,
    onApplyPreset: (
        ThemeMode,
        Boolean,
        ThemeAccent,
        WallpaperStyle,
        Boolean,
        AnimationStyle,
        TextStyleOption,
        CornerStyle
    ) -> Unit,
    onResetDefaults: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val semantic = LocalBrowserColors.current
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onPickCustomWallpaperUri(uri)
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
                        modifier = Modifier.testTag("theme_studio_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                title = {
                    Text(
                        text = "Theme Studio",
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                actions = {
                    TextButton(
                        onClick = onResetDefaults,
                        modifier = Modifier.testTag("theme_studio_reset_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RestartAlt,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(" Reset")
                    }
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
                item {
                    LiveThemePreviewCard(
                        settings = settings,
                        isDark = semantic.isDark
                    )
                }

                item {
                    CuratedPresetsSection(
                        settings = settings,
                        isDark = semantic.isDark,
                        onApplyPreset = onApplyPreset
                    )
                }

                item {
                    ModeAndAccentSection(
                        settings = settings,
                        isDark = semantic.isDark,
                        onSetThemeMode = onSetThemeMode,
                        onSetOledBlackMode = onSetOledBlackMode,
                        onSetThemeAccent = onSetThemeAccent,
                        onSetCustomAccentArgb = onSetCustomAccentArgb
                    )
                }

                item {
                    WallpaperAndBackdropSection(
                        settings = settings,
                        onSetWallpaperStyle = onSetWallpaperStyle,
                        onLaunchGalleryPicker = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        onSetAnimatedWallpaper = onSetAnimatedWallpaper,
                        onSetWallpaperDim = onSetWallpaperDim,
                        onSetWallpaperBlur = onSetWallpaperBlur,
                        onSetSurfaceOpacity = onSetSurfaceOpacity
                    )
                }

                item {
                    AnimationsAndShapeSection(
                        settings = settings,
                        onSetAnimationStyle = onSetAnimationStyle,
                        onSetIconEffect = onSetIconEffect,
                        onSetCornerStyle = onSetCornerStyle,
                        onSetBottomAddressBar = onSetBottomAddressBar,
                        onSetSingleLineToolbar = onSetSingleLineToolbar,
                        onSetShowNavBack = onSetShowNavBack,
                        onSetShowNavForward = onSetShowNavForward,
                        onSetShowNavHome = onSetShowNavHome,
                        onSetShowNavDownload = onSetShowNavDownload
                    )
                }

                item {
                    TextStyleAndSizeSection(
                        settings = settings,
                        onSetTextStyleOption = onSetTextStyleOption,
                        onSetUiTextScale = onSetUiTextScale,
                        onSetWebTextZoom = onSetWebTextZoom
                    )
                }
            }
        }
    }
}

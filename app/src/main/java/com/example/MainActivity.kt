package com.example

import android.content.Intent
import android.content.res.Configuration
import android.media.AudioManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModelProvider
import com.example.browser.BrowserViewModel
import com.example.ui.AABrowseApp

class MainActivity : ComponentActivity() {

    private lateinit var viewModel: BrowserViewModel
    private var inPipMode by mutableStateOf(false)
    private var showLaunchIntro by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        volumeControlStream = AudioManager.STREAM_MUSIC

        viewModel = ViewModelProvider(
            this,
            BrowserViewModel.Factory(application)
        )[BrowserViewModel::class.java]

        if (savedInstanceState == null) {
            if (isExternalOpenIntent(intent)) {
                handleIncomingIntent(intent)
            } else {
                showLaunchIntro = true
                viewModel.openHomeTabOnLaunch()
            }
        }

        setContent {
            AABrowseApp(
                viewModel = viewModel,
                isInPictureInPictureMode = inPipMode,
                showLaunchIntro = showLaunchIntro,
                onLaunchIntroFinished = { showLaunchIntro = false },
                onExitApp = { removeTask ->
                    if (removeTask) {
                        finishAndRemoveTask()
                    } else {
                        finish()
                    }
                }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (isExternalOpenIntent(intent)) {
            showLaunchIntro = false
        }
        handleIncomingIntent(intent)
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPipMode = isInPictureInPictureMode
    }

    private fun isExternalOpenIntent(intent: Intent?): Boolean {
        if (intent == null) return false
        return when (intent.action) {
            Intent.ACTION_VIEW -> intent.data != null
            Intent.ACTION_SEND -> {
                val hasStream = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, android.net.Uri::class.java) != null
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra<android.net.Uri>(Intent.EXTRA_STREAM) != null
                }
                hasStream || !intent.getStringExtra(Intent.EXTRA_TEXT).isNullOrBlank()
            }
            else -> false
        }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            Intent.ACTION_VIEW -> {
                val uri = intent.data
                val url = intent.dataString
                val scheme = uri?.scheme?.lowercase()
                when {
                    scheme == "http" || scheme == "https" -> {
                        if (!url.isNullOrBlank()) {
                            viewModel.openUrlInNewTab(url, incognito = false, switchToTab = true)
                        }
                    }
                    uri != null -> {
                        viewModel.openDocumentUri(
                            uri = uri,
                            mimeType = intent.type
                        )
                    }
                }
            }
            Intent.ACTION_SEND -> {
                val streamUri = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, android.net.Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                if (streamUri != null) {
                    viewModel.openDocumentUri(uri = streamUri, mimeType = intent.type)
                    return
                }
                val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
                if (sharedText.isNotEmpty()) {
                    val urlMatch = Regex("""https?://[^\s<>"']+""").find(sharedText)?.value
                    viewModel.openUrlInNewTab(
                        url = urlMatch ?: sharedText,
                        incognito = false,
                        switchToTab = true
                    )
                }
            }
        }
    }
}

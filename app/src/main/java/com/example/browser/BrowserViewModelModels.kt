package com.example.browser

import com.example.audio.AudioEffectConfig

sealed interface WebViewCommand {
    data class LoadUrl(val tabId: String, val url: String) : WebViewCommand
    data class LoadUrlBypassHiddenGuard(val tabId: String, val url: String) : WebViewCommand
    data class GoBack(val tabId: String) : WebViewCommand
    data class GoForward(val tabId: String) : WebViewCommand
    data class Reload(val tabId: String) : WebViewCommand
    data class StopLoading(val tabId: String) : WebViewCommand
    data class DestroyTab(val tabId: String) : WebViewCommand
    data class FindInPage(val tabId: String, val query: String) : WebViewCommand
    data class FindNext(val tabId: String, val forward: Boolean) : WebViewCommand
    data class ClearFind(val tabId: String) : WebViewCommand
    data class ExtractPageSource(val tabId: String) : WebViewCommand
    data class ExtractReaderMode(val tabId: String) : WebViewCommand
    data class ExtractTextForTts(val tabId: String) : WebViewCommand
    data class SaveWebArchive(val tabId: String, val targetPath: String) : WebViewCommand
    data class PrintPage(val tabId: String, val jobName: String) : WebViewCommand
    data class ForceVideoFullscreen(val tabId: String) : WebViewCommand
    data class ToggleElementPicker(val tabId: String, val active: Boolean) : WebViewCommand
    data class SetTabMuted(val tabId: String, val muted: Boolean) : WebViewCommand
    data class SetBackgroundPlay(val activeTabId: String, val enabled: Boolean) : WebViewCommand
    data class AutofillLogin(val tabId: String, val username: String, val password: String) : WebViewCommand
    data class DispatchExtensionMessage(val tabId: String, val extId: String, val messageJson: String) : WebViewCommand
    data class ApplyAudioDsp(val config: AudioEffectConfig) : WebViewCommand
    data class ApplyDesktopModeAndReload(
        val tabId: String,
        val desktopMode: Boolean,
        val targetUrl: String
    ) : WebViewCommand
    data object ClearAllWebData : WebViewCommand
}

data class PageSourceData(
    val title: String,
    val url: String,
    val html: String
)

data class PendingCredentialPrompt(
    val host: String,
    val url: String,
    val username: String,
    val password: String,
    val existingCredentialId: Long? = null
)

data class PendingImportReview(
    val fileName: String,
    val parsed: ParsedBackupData
)

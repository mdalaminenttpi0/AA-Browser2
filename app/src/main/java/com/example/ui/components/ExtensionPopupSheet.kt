package com.example.ui.components

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.local.ExtensionEntity
import com.example.extensions.ChromeExtensionEngine
import com.example.extensions.ExtensionJsBridge

@SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExtensionPopupSheet(
    extension: ExtensionEntity,
    openOptions: Boolean,
    activeTabUrl: String,
    activeTabTitle: String,
    onOpenTab: (String) -> Unit,
    onSendMessageToActiveTab: (extId: String, messageJson: String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val relativePath = remember(extension, openOptions) {
        if (openOptions && !extension.optionsPath.isNullOrBlank()) {
            extension.optionsPath
        } else {
            extension.popupPath ?: extension.optionsPath ?: "index.html"
        }
    }
    val entryUrl = remember(extension.id, relativePath) {
        ChromeExtensionEngine.extensionVirtualBaseUrl(extension.id) + relativePath.trimStart('/')
    }
    val polyfillJs = remember(extension) {
        ChromeExtensionEngine.buildChromePolyfillScript(extension)
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Extension,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = extension.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (openOptions) "Extension Options" else "Extension Popup",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close extension popup")
                }
            }

            HorizontalDivider()

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 340.dp, max = 520.dp)
                    .clip(RoundedCornerShape(14.dp))
            ) {
                AndroidView(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 340.dp, max = 520.dp),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT
                            )
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.allowFileAccess = true
                            settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE

                            val bridge = ExtensionJsBridge(
                                context = context.applicationContext,
                                onOpenTab = { url -> post { onOpenTab(url); onDismiss() } },
                                onSendMessageToTab = { extId, msgJson ->
                                    post { onSendMessageToActiveTab(extId, msgJson) }
                                },
                                activeTabProvider = { activeTabUrl to activeTabTitle }
                            )
                            addJavascriptInterface(bridge, "AABrowseExtBridge")

                            webViewClient = object : WebViewClient() {
                                override fun shouldInterceptRequest(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): WebResourceResponse? {
                                    val reqUrl = request?.url?.toString() ?: return null
                                    return ChromeExtensionEngine.interceptExtensionAssetRequest(extension, reqUrl)
                                        ?: super.shouldInterceptRequest(view, request)
                                }

                                override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                                    view?.evaluateJavascript(
                                        """
                                        $polyfillJs
                                        window.chrome = window.__aaExtChrome[${org.json.JSONObject.quote(extension.id)}];
                                        window.browser = window.chrome;
                                        """.trimIndent(),
                                        null
                                    )
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    view?.evaluateJavascript(
                                        """
                                        $polyfillJs
                                        window.chrome = window.__aaExtChrome[${org.json.JSONObject.quote(extension.id)}];
                                        window.browser = window.chrome;
                                        """.trimIndent(),
                                        null
                                    )
                                }
                            }
                            loadUrl(entryUrl)
                        }
                    },
                    onRelease = { wv ->
                        wv.stopLoading()
                        wv.loadUrl("about:blank")
                        wv.removeAllViews()
                        wv.destroy()
                    }
                )
            }
        }
    }
}

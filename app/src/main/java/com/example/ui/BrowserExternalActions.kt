package com.example.ui

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.example.MainActivity
import com.example.R

internal fun copyToClipboard(context: Context, label: String, text: String) {
    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cb.setPrimaryClip(ClipData.newPlainText(label, text))
}

internal fun extractLinksFromClipboard(context: Context): List<String> {
    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip = cb.primaryClip ?: return emptyList()
    val regex = Regex("""https?://[^\s<>"']+""")
    val urls = mutableListOf<String>()
    for (i in 0 until clip.itemCount) {
        val text = clip.getItemAt(i).coerceToText(context)?.toString() ?: continue
        regex.findAll(text).forEach { match ->
            urls.add(match.value.trimEnd('.', ',', ')', ']'))
        }
    }
    return urls.distinct()
}

internal fun pinShortcutToHomescreen(
    context: Context,
    title: String,
    url: String,
    onMessage: (String) -> Unit
) {
    if (!ShortcutManagerCompat.isRequestPinShortcutSupported(context)) {
        onMessage("Your home screen launcher does not support pinned shortcuts")
        return
    }
    val shortcut = ShortcutInfoCompat.Builder(context, "aa_pin_${url.hashCode()}")
        .setShortLabel(title.take(24))
        .setLongLabel(title.take(48))
        .setIcon(IconCompat.createWithResource(context, R.mipmap.ic_launcher))
        .setIntent(
            Intent(Intent.ACTION_VIEW, Uri.parse(url), context, MainActivity::class.java)
        )
        .build()
    ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
    onMessage("Shortcut requested for \"$title\"")
}

internal fun openUrlInExternalBrowser(
    context: Context,
    url: String,
    chooserTitle: String,
    onMessage: (String) -> Unit
) {
    runCatching {
        val viewIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        val matches = context.packageManager.queryIntentActivities(
            viewIntent,
            PackageManager.MATCH_DEFAULT_ONLY
        ).filter { it.activityInfo.packageName != context.packageName }

        if (matches.isEmpty()) {
            context.startActivity(Intent.createChooser(viewIntent, chooserTitle))
        } else {
            val targetedIntents = matches.map { info ->
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    setPackage(info.activityInfo.packageName)
                }
            }
            val chooser = Intent.createChooser(targetedIntents.first(), chooserTitle).apply {
                if (targetedIntents.size > 1) {
                    putExtra(Intent.EXTRA_INITIAL_INTENTS, targetedIntents.drop(1).toTypedArray())
                }
            }
            context.startActivity(chooser)
        }
    }.onFailure {
        onMessage("No external browser available")
    }
}

internal fun openUrlInNativeApp(
    context: Context,
    url: String,
    onMessage: (String) -> Unit
) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val nonBrowserIntent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_REQUIRE_NON_BROWSER)
        }
        try {
            context.startActivity(nonBrowserIntent)
        } catch (_: ActivityNotFoundException) {
            onMessage("No installed native app handles this link")
        }
    } else {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        val browserPackages = context.packageManager.queryIntentActivities(
            Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")),
            PackageManager.MATCH_DEFAULT_ONLY
        ).map { it.activityInfo.packageName }.toSet()

        val nativeMatch = context.packageManager.queryIntentActivities(
            intent,
            PackageManager.MATCH_DEFAULT_ONLY
        ).firstOrNull {
            it.activityInfo.packageName != context.packageName &&
                !browserPackages.contains(it.activityInfo.packageName)
        }

        if (nativeMatch != null) {
            context.startActivity(intent.apply { setPackage(nativeMatch.activityInfo.packageName) })
        } else {
            onMessage("No installed native app handles this link")
        }
    }
}

internal fun enterPictureInPicture(context: Context, onMessage: (String) -> Unit) {
    val activity = context as? Activity
    if (activity == null) {
        onMessage("Picture-in-Picture unavailable")
        return
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        runCatching {
            activity.enterPictureInPictureMode(PictureInPictureParams.Builder().build())
        }.onFailure {
            onMessage("Picture-in-Picture failed: ${it.localizedMessage ?: "Unsupported"}")
        }
    } else {
        onMessage("Picture-in-Picture requires Android 8.0+")
    }
}

package com.example

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.example.browser.AppIconManager
import com.example.browser.BrowserDownloadHelper
import com.example.data.prefs.BrowserIconEffect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("AA browse", appName)
  }

  @Test
  fun `launch intro raw resource is bundled and readable`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    context.resources.openRawResource(R.raw.launch_intro).use { stream ->
      val header = ByteArray(16)
      val bytesRead = stream.read(header)
      assertTrue(bytesRead > 0)
    }
  }

  @Test
  fun `app icon manager switches launcher activity aliases cleanly`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val pm = context.packageManager

    // Switching away from NORMAL and then back through all icon aliases exercises every transition
    val sequence = BrowserIconEffect.entries.filter { it != BrowserIconEffect.NORMAL } + BrowserIconEffect.NORMAL
    sequence.forEach { targetEffect ->
      assertTrue(AppIconManager.applyLauncherAppIcon(context, targetEffect))
      val targetState = pm.getComponentEnabledSetting(
        ComponentName(context.packageName, AppIconManager.aliasClassNameFor(targetEffect))
      )
      assertEquals(PackageManager.COMPONENT_ENABLED_STATE_ENABLED, targetState)

      BrowserIconEffect.entries
        .filter { it != targetEffect }
        .forEach { otherEffect ->
          val otherState = pm.getComponentEnabledSetting(
            ComponentName(context.packageName, AppIconManager.aliasClassNameFor(otherEffect))
          )
          assertEquals(PackageManager.COMPONENT_ENABLED_STATE_DISABLED, otherState)
        }
    }
  }

  @Test
  fun `download helper validates scheme and creates unique entity`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val invalid = BrowserDownloadHelper.prepareDownloadEntity(context, "javascript:alert(1)")
    assertTrue(invalid.isFailure)

    val valid = BrowserDownloadHelper.prepareDownloadEntity(
      context = context,
      url = "https://example.com/files/guide.pdf",
      mimeType = "application/pdf"
    )
    assertTrue(valid.isSuccess)
    val entity = valid.getOrThrow()
    assertTrue(entity.fileName.endsWith(".pdf"))
    assertEquals("application/pdf", entity.mimeType)
  }
}

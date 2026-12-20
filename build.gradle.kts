import java.io.File
import java.util.Base64
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction

// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
  alias(libs.plugins.android.application) apply false
  alias(libs.plugins.kotlin.compose) apply false
  alias(libs.plugins.google.devtools.ksp) apply false
  alias(libs.plugins.secrets) apply false
  alias(libs.plugins.google.services) apply false
}

abstract class DecodeDebugKeystoreTask : DefaultTask() {
  @get:Internal abstract val base64File: RegularFileProperty

  @get:Internal abstract val keystoreFile: RegularFileProperty

  @TaskAction
  fun decode() {
    val outFile = keystoreFile.get().asFile
    if (outFile.exists()) return
    outFile.parentFile?.mkdirs()

    val inFile = base64File.get().asFile
    if (inFile.exists()) {
      val cleaned = inFile.readText().replace(Regex("\\s+"), "")
      if (cleaned.isNotEmpty()) {
        outFile.writeBytes(Base64.getDecoder().decode(cleaned))
        return
      }
    }

    val isWindows = System.getProperty("os.name").lowercase().contains("win")
    val exeName = if (isWindows) "keytool.exe" else "keytool"
    val javaHomeKeytool = File(System.getProperty("java.home"), "bin/$exeName")
    val keytoolCmd = if (javaHomeKeytool.exists()) javaHomeKeytool.absolutePath else exeName

    val process =
      ProcessBuilder(
          keytoolCmd,
          "-genkeypair",
          "-v",
          "-keystore",
          outFile.absolutePath,
          "-storepass",
          "android",
          "-alias",
          "androiddebugkey",
          "-keypass",
          "android",
          "-keyalg",
          "RSA",
          "-keysize",
          "2048",
          "-validity",
          "10000",
          "-dname",
          "CN=Android Debug,O=Android,C=US",
        )
        .redirectErrorStream(true)
        .start()
    val output = process.inputStream.bufferedReader().readText()
    val exitCode = process.waitFor()
    if (exitCode != 0 || !outFile.exists()) {
      throw GradleException("Failed to create debug.keystore via keytool (exit=$exitCode): $output")
    }
  }
}

val decodeDebugKeystore =
  tasks.register<DecodeDebugKeystoreTask>("decodeDebugKeystore") {
    base64File.set(layout.projectDirectory.file("debug.keystore.base64"))
    keystoreFile.set(layout.projectDirectory.file("debug.keystore"))
  }

subprojects {
  tasks
    .matching {
      (it.name.startsWith("validateSigning") && it.name.contains("Debug")) ||
        it.name == "preDebugBuild" ||
        it.name == "signDebugBundle"
    }
    .configureEach { dependsOn(decodeDebugKeystore) }
}

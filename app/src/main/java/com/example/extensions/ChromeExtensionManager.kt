package com.example.extensions

import android.content.Context
import android.net.Uri
import com.example.data.local.ExtensionEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipInputStream

data class FeaturedChromeExtension(
    val id: String,
    val name: String,
    val summary: String,
    val category: String
)

val FEATURED_CHROME_EXTENSIONS = listOf(
    FeaturedChromeExtension(
        id = "eimadpbcbfnmbkopoojfekhnkhdbieeh",
        name = "Dark Reader",
        summary = "Dark theme for every website. Take care of your eyes using dark mode on web pages.",
        category = "Appearance"
    ),
    FeaturedChromeExtension(
        id = "ddkjiahejlhfcafbddmgiahcphecmpfh",
        name = "uBlock Origin Lite",
        summary = "An efficient content & ad blocker built for modern browsers.",
        category = "Privacy"
    ),
    FeaturedChromeExtension(
        id = "mnjggcdmjocbbbhaepdhchncahnbgone",
        name = "SponsorBlock",
        summary = "Skip sponsorships, intros, and outros on YouTube videos automatically.",
        category = "Video"
    ),
    FeaturedChromeExtension(
        id = "bcjindcccaagfpapjjmafapmmgkkhgoa",
        name = "JSON Formatter",
        summary = "Makes JSON responses easy to read with collapsible syntax highlighting.",
        category = "Developer"
    ),
    FeaturedChromeExtension(
        id = "clngdbkpkpeebahjckkjfobafhncgmne",
        name = "Stylus",
        summary = "Redesign the web with custom CSS userstyles and themes.",
        category = "Styling"
    ),
    FeaturedChromeExtension(
        id = "gebbhagfogifgggkldgodflihgfeippi",
        name = "Return YouTube Dislike",
        summary = "Restores dislike counts on YouTube video pages.",
        category = "Video"
    )
)

object ChromeExtensionManager {

    private val EXT_ID_REGEX = Regex("""\b([a-p]{32})\b""")

    fun extractChromeExtensionId(input: String): String? {
        val trimmed = input.trim().lowercase(Locale.ROOT)
        if (trimmed.matches(Regex("^[a-p]{32}$"))) return trimmed
        return EXT_ID_REGEX.find(trimmed)?.groupValues?.getOrNull(1)
    }

    fun isChromeWebStoreUrl(url: String): Boolean {
        val lower = url.lowercase(Locale.ROOT)
        return lower.contains("chromewebstore.google.com") || lower.contains("chrome.google.com/webstore")
    }

    suspend fun installFromChromeWebStore(
        context: Context,
        idOrUrl: String
    ): Result<ExtensionEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val extId = extractChromeExtensionId(idOrUrl)
                ?: throw IllegalArgumentException("Invalid Chrome Web Store link or 32-char Extension ID")

            val tempFile = File(context.cacheDir, "cws_${extId}.crx")
            val primaryUrl =
                "https://clients2.google.com/service/update2/crx?response=redirect&prodversion=131.0.6778.200&acceptformat=crx2,crx3&x=id%3D${extId}%26uc"
            val fallbackUrl =
                "https://clients2.google.com/service/update2/crx?response=redirect&os=linux&arch=x86-64&os_arch=x86-64&nacl_arch=x86-64&prod=chromiumcrx&prodchannel=stable&prodversion=131.0.6778.200&acceptformat=crx2,crx3&x=id%3D${extId}%26uc"

            val downloaded = runCatching { downloadWithRedirects(primaryUrl, tempFile) }
                .recoverCatching { downloadWithRedirects(fallbackUrl, tempFile) }
            downloaded.getOrThrow()

            val entity = unpackAndParsePackage(
                context = context,
                packageFile = tempFile,
                explicitExtId = extId,
                sourceUrl = "https://chromewebstore.google.com/detail/$extId"
            )
            tempFile.delete()
            entity
        }
    }

    suspend fun installFromLocalUri(
        context: Context,
        uri: Uri
    ): Result<ExtensionEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val tempFile = File(context.cacheDir, "local_ext_${System.currentTimeMillis()}.crx")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempFile).use { output -> input.copyTo(output) }
            } ?: throw IllegalStateException("Could not open selected extension file")

            val entity = unpackAndParsePackage(
                context = context,
                packageFile = tempFile,
                explicitExtId = null,
                sourceUrl = uri.toString()
            )
            tempFile.delete()
            entity
        }
    }

    suspend fun installFromDirectPackageUrl(
        context: Context,
        packageUrl: String
    ): Result<ExtensionEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val tempFile = File(context.cacheDir, "dl_ext_${System.currentTimeMillis()}.crx")
            downloadWithRedirects(packageUrl, tempFile)
            val extId = extractChromeExtensionId(packageUrl)
            val entity = unpackAndParsePackage(
                context = context,
                packageFile = tempFile,
                explicitExtId = extId,
                sourceUrl = packageUrl
            )
            tempFile.delete()
            entity
        }
    }

    fun uninstallExtensionFiles(installDir: String) {
        runCatching { File(installDir).deleteRecursively() }
    }

    private fun downloadWithRedirects(startUrl: String, targetFile: File) {
        var currentUrl = startUrl
        var redirects = 0
        while (redirects < 8) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 20_000
                readTimeout = 45_000
                setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.6778.200 Safari/537.36"
                )
            }
            val code = conn.responseCode
            if (code in 300..399) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank()) throw IllegalStateException("Empty redirect from Chrome Web Store")
                currentUrl = URL(URL(currentUrl), loc).toString()
                redirects++
                continue
            }
            if (code !in 200..299) {
                conn.disconnect()
                throw IllegalStateException("Chrome Web Store returned HTTP $code")
            }
            conn.inputStream.use { input ->
                FileOutputStream(targetFile).use { output ->
                    val buf = ByteArray(16 * 1024)
                    var total = 0L
                    while (true) {
                        val read = input.read(buf)
                        if (read == -1) break
                        total += read
                        if (total > 80L * 1024L * 1024L) {
                            throw IllegalStateException("Extension package exceeds 80 MB limit")
                        }
                        output.write(buf, 0, read)
                    }
                }
            }
            conn.disconnect()
            return
        }
        throw IllegalStateException("Too many redirects from Chrome Web Store")
    }

    private fun unpackAndParsePackage(
        context: Context,
        packageFile: File,
        explicitExtId: String?,
        sourceUrl: String
    ): ExtensionEntity {
        val extId = explicitExtId ?: ("local_" + UUID.randomUUID().toString().replace("-", "").take(16))
        val extensionsRoot = File(context.filesDir, "extensions").apply { mkdirs() }
        val targetDir = File(extensionsRoot, extId)
        if (targetDir.exists()) targetDir.deleteRecursively()
        targetDir.mkdirs()

        val zipOffset = detectZipOffset(packageFile)
        FileInputStream(packageFile).use { rawFis ->
            var remaining = zipOffset
            while (remaining > 0) {
                val skipped = rawFis.skip(remaining)
                if (skipped <= 0) break
                remaining -= skipped
            }
            extractZipStream(BufferedInputStream(rawFis), targetDir)
        }

        // Flatten if archive wrapped files inside a single subfolder
        val effectiveDir = locateManifestRoot(targetDir)
        val manifestFile = File(effectiveDir, "manifest.json")
        if (!manifestFile.exists()) {
            targetDir.deleteRecursively()
            throw IllegalStateException("Package does not contain a valid manifest.json")
        }

        val manifest = JSONObject(manifestFile.readText())
        val locales = ChromeExtensionEngine.loadLocalesMap(effectiveDir)

        val rawName = manifest.optString("name", extId)
        val rawDesc = manifest.optString("description", "")
        val resolvedName = resolveMessage(rawName, locales).ifBlank { extId }
        val resolvedDesc = resolveMessage(rawDesc, locales)
        val version = manifest.optString("version", "1.0")

        val iconRel = findBestIconPath(manifest)
        val iconFullPath = iconRel?.let { ChromeExtensionEngine.resolveSafeFile(effectiveDir, it)?.takeIf { f -> f.exists() }?.absolutePath }

        val popupPath = findPopupPath(manifest)
        val optionsPath = findOptionsPath(manifest)

        val parsedScripts = JSONArray()
        val csArr = manifest.optJSONArray("content_scripts")
        if (csArr != null) {
            for (i in 0 until csArr.length()) {
                val item = csArr.optJSONObject(i) ?: continue
                val normalized = JSONObject()
                    .put("matches", item.optJSONArray("matches") ?: JSONArray())
                    .put("excludeMatches", item.optJSONArray("exclude_matches") ?: JSONArray())
                    .put("js", item.optJSONArray("js") ?: JSONArray())
                    .put("css", item.optJSONArray("css") ?: JSONArray())
                    .put("runAt", item.optString("run_at", "document_idle"))
                    .put("allFrames", item.optBoolean("all_frames", false))
                parsedScripts.put(normalized)
            }
        }

        val dnrCount = countDnrRules(effectiveDir, manifest)

        return ExtensionEntity(
            id = extId,
            name = resolvedName,
            version = version,
            description = resolvedDesc,
            installDir = effectiveDir.absolutePath,
            iconPath = iconFullPath,
            popupPath = popupPath,
            optionsPath = optionsPath,
            contentScriptsJson = parsedScripts.toString(),
            dnrRulesCount = dnrCount,
            enabled = true,
            sourceUrl = sourceUrl
        )
    }

    internal fun detectZipOffset(file: File): Long {
        FileInputStream(file).use { fis ->
            val header = ByteArray(16)
            val read = fis.read(header)
            if (read < 4) throw IllegalStateException("Corrupt or empty extension package")

            // Raw ZIP: "PK\x03\x04"
            if (header[0] == 0x50.toByte() && header[1] == 0x4B.toByte() &&
                header[2] == 0x03.toByte() && header[3] == 0x04.toByte()
            ) {
                return 0L
            }

            // Chrome CRX magic: "Cr24"
            if (header[0] == 'C'.code.toByte() && header[1] == 'r'.code.toByte() &&
                header[2] == '2'.code.toByte() && header[3] == '4'.code.toByte() && read >= 12
            ) {
                val version = readLeInt(header, 4)
                val offset = when (version) {
                    2L -> {
                        if (read < 16) throw IllegalStateException("Invalid CRX2 header")
                        val pubKeyLen = readLeInt(header, 8)
                        val sigLen = readLeInt(header, 12)
                        16L + pubKeyLen + sigLen
                    }
                    3L -> {
                        val headerSize = readLeInt(header, 8)
                        12L + headerSize
                    }
                    else -> throw IllegalStateException("Unsupported CRX version: $version")
                }
                if (offset in 12L until file.length()) {
                    return offset
                }
            }
        }

        // Fallback scan for PK\x03\x04 within first 128 KB
        FileInputStream(file).use { fis ->
            val buf = ByteArray(128 * 1024)
            val len = fis.read(buf)
            for (i in 0 until (len - 4)) {
                if (buf[i] == 0x50.toByte() && buf[i + 1] == 0x4B.toByte() &&
                    buf[i + 2] == 0x03.toByte() && buf[i + 3] == 0x04.toByte()
                ) {
                    return i.toLong()
                }
            }
        }
        throw IllegalStateException("File is not a valid Chrome .crx or .zip extension")
    }

    private fun readLeInt(bytes: ByteArray, offset: Int): Long {
        val b0 = bytes[offset].toLong() and 0xFF
        val b1 = bytes[offset + 1].toLong() and 0xFF
        val b2 = bytes[offset + 2].toLong() and 0xFF
        val b3 = bytes[offset + 3].toLong() and 0xFF
        return b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
    }

    private fun extractZipStream(stream: InputStream, destDir: File) {
        val destCanon = destDir.canonicalPath + File.separator
        ZipInputStream(stream).use { zis ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val entry = zis.nextEntry ?: break
                val outFile = File(destDir, entry.name)
                if (!outFile.canonicalPath.startsWith(destCanon)) {
                    zis.closeEntry()
                    continue
                }
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { fos ->
                        while (true) {
                            val n = zis.read(buf)
                            if (n <= 0) break
                            fos.write(buf, 0, n)
                        }
                    }
                }
                zis.closeEntry()
            }
        }
    }

    private fun locateManifestRoot(dir: File): File {
        if (File(dir, "manifest.json").exists()) return dir
        val subDirs = dir.listFiles()?.filter { it.isDirectory } ?: emptyList()
        if (subDirs.size == 1 && File(subDirs.first(), "manifest.json").exists()) {
            return subDirs.first()
        }
        return dir
    }

    internal fun resolveMessage(raw: String, locales: Map<String, String>): String {
        val regex = Regex("""__MSG_([A-Za-z0-9_@]+)__""")
        return regex.replace(raw) { match ->
            val key = match.groupValues[1]
            locales[key]
                ?: locales.entries.firstOrNull { it.key.equals(key, ignoreCase = true) }?.value
                ?: match.value
        }
    }

    private fun findBestIconPath(manifest: JSONObject): String? {
        val preferredSizes = listOf("128", "96", "64", "48", "32", "16")
        val iconsObj = manifest.optJSONObject("icons")
        if (iconsObj != null) {
            preferredSizes.forEach { size ->
                val p = iconsObj.optString(size)
                if (p.isNotBlank()) return p
            }
            val firstKey = iconsObj.keys().asSequence().firstOrNull()
            if (firstKey != null) return iconsObj.optString(firstKey)
        }
        val actionObj = manifest.optJSONObject("action") ?: manifest.optJSONObject("browser_action")
        val defaultIcon = actionObj?.opt("default_icon")
        return when (defaultIcon) {
            is String -> defaultIcon.takeIf { it.isNotBlank() }
            is JSONObject -> preferredSizes.firstNotNullOfOrNull { s ->
                defaultIcon.optString(s).takeIf { it.isNotBlank() }
            }
            else -> null
        }
    }

    private fun findPopupPath(manifest: JSONObject): String? {
        val popup = manifest.optJSONObject("action")?.optString("default_popup")
            ?.takeIf { it.isNotBlank() }
            ?: manifest.optJSONObject("browser_action")?.optString("default_popup")
                ?.takeIf { it.isNotBlank() }
            ?: manifest.optJSONObject("page_action")?.optString("default_popup")
                ?.takeIf { it.isNotBlank() }
        return popup?.trimStart('/', '.')?.trimStart('/')
    }

    private fun findOptionsPath(manifest: JSONObject): String? {
        val options = manifest.optJSONObject("options_ui")?.optString("page")
            ?.takeIf { it.isNotBlank() }
            ?: manifest.optString("options_page").takeIf { it.isNotBlank() }
        return options?.trimStart('/', '.')?.trimStart('/')
    }

    private fun countDnrRules(installDir: File, manifest: JSONObject): Int {
        val dnr = manifest.optJSONObject("declarative_net_request") ?: return 0
        val resources = dnr.optJSONArray("rule_resources") ?: return 0
        var count = 0
        for (i in 0 until resources.length()) {
            val resObj = resources.optJSONObject(i) ?: continue
            if (!resObj.optBoolean("enabled", true)) continue
            val path = resObj.optString("path")
            val f = ChromeExtensionEngine.resolveSafeFile(installDir, path) ?: continue
            if (f.exists()) {
                runCatching { count += JSONArray(f.readText()).length() }
            }
        }
        return count
    }

    fun extractDnrBlockPatterns(extensions: List<ExtensionEntity>): List<String> {
        val patterns = mutableListOf<String>()
        for (ext in extensions) {
            if (!ext.enabled || ext.dnrRulesCount <= 0) continue
            val dir = File(ext.installDir)
            val manifestFile = File(dir, "manifest.json")
            if (!manifestFile.exists()) continue
            runCatching {
                val manifest = JSONObject(manifestFile.readText())
                val resources = manifest.optJSONObject("declarative_net_request")
                    ?.optJSONArray("rule_resources") ?: return@runCatching
                for (i in 0 until resources.length()) {
                    val res = resources.optJSONObject(i) ?: continue
                    if (!res.optBoolean("enabled", true)) continue
                    val ruleFile = ChromeExtensionEngine.resolveSafeFile(dir, res.optString("path")) ?: continue
                    if (!ruleFile.exists()) continue
                    val arr = JSONArray(ruleFile.readText())
                    val limit = minOf(arr.length(), 400)
                    for (j in 0 until limit) {
                        val rule = arr.optJSONObject(j) ?: continue
                        val actionType = rule.optJSONObject("action")?.optString("type") ?: continue
                        if (actionType != "block") continue
                        val filter = rule.optJSONObject("condition")?.optString("urlFilter") ?: continue
                        val clean = filter.removePrefix("||").removePrefix("|").removePrefix("http*://")
                            .substringBefore('^').substringBefore('*').trim()
                        if (clean.length >= 4 && clean.contains('.')) {
                            patterns.add(clean.lowercase(Locale.ROOT))
                        }
                    }
                }
            }
        }
        return patterns.distinct()
    }
}

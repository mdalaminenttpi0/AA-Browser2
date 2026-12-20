package com.example.browser

import java.util.Locale

enum class HtmlPreviewViewMode(val label: String) {
    SPLIT("Split"),
    PREVIEW("Preview"),
    CODE("Code")
}

enum class HtmlConsoleLevel {
    LOG,
    WARN,
    ERROR
}

data class HtmlConsoleEntry(
    val level: HtmlConsoleLevel,
    val message: String,
    val lineNumber: Int
)

data class HtmlPreviewState(
    val title: String = "HTML Preview",
    val html: String = HtmlPreviewUtils.DEFAULT_TEMPLATE,
    val baseUrl: String? = null
)

object HtmlPreviewUtils {

    val HTML_PICKER_MIMES = arrayOf(
        "text/html",
        "application/xhtml+xml",
        "text/plain"
    )

    const val DEFAULT_BASE_URL = "https://preview.local/"

    val DEFAULT_TEMPLATE = """
        <!DOCTYPE html>
        <html lang="en">
        <head>
          <meta charset="UTF-8" />
          <meta name="viewport" content="width=device-width, initial-scale=1.0" />
          <title>HTML Preview</title>
          <style>
            * { box-sizing: border-box; }
            body {
              margin: 0;
              min-height: 100vh;
              font-family: system-ui, -apple-system, sans-serif;
              background: linear-gradient(135deg, #0f172a, #1e293b);
              color: #f8fafc;
              display: grid;
              place-items: center;
              padding: 24px;
            }
            .card {
              width: min(100%, 460px);
              background: rgba(255, 255, 255, 0.08);
              border: 1px solid rgba(255, 255, 255, 0.16);
              border-radius: 20px;
              padding: 24px;
              box-shadow: 0 20px 40px rgba(0, 0, 0, 0.35);
            }
            h1 { margin: 0 0 8px; font-size: 1.5rem; color: #38bdf8; }
            p { margin: 0 0 18px; line-height: 1.6; color: #cbd5e1; }
            button {
              border: none;
              border-radius: 12px;
              padding: 10px 18px;
              font-size: 0.95rem;
              font-weight: 600;
              background: #38bdf8;
              color: #0f172a;
              cursor: pointer;
            }
          </style>
        </head>
        <body>
          <div class="card">
            <h1>AA Browse HTML Preview</h1>
            <p>Edit HTML, CSS, or JavaScript in Code or Split view to see instant live changes.</p>
            <button onclick="bump()">Clicks: <span id="count">0</span></button>
          </div>
          <script>
            let n = 0;
            function bump() {
              n++;
              document.getElementById('count').textContent = n;
              console.log('Button clicked:', n);
            }
          </script>
        </body>
        </html>
    """.trimIndent()

    fun isHtmlDocument(fileName: String?, mimeType: String?): Boolean {
        val ext = fileName
            ?.substringBefore('?')
            ?.substringBefore('#')
            ?.substringAfterLast('.', "")
            ?.lowercase(Locale.US)
            .orEmpty()
        val mime = mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.US).orEmpty()
        return ext in setOf("html", "htm", "xhtml") ||
            mime == "text/html" ||
            mime == "application/xhtml+xml"
    }

    /**
     * Ensures raw HTML fragments or documents missing UTF-8 / viewport metadata render cleanly
     * without altering complete HTML documents that already declare `<html` or `<!doctype`.
     */
    fun normalizeForPreview(rawHtml: String): String {
        val trimmed = rawHtml.trim()
        if (trimmed.isEmpty()) {
            return """<!DOCTYPE html><html><head><meta charset="UTF-8"><meta name="viewport" content="width=device-width, initial-scale=1.0"></head><body></body></html>"""
        }
        val lower = trimmed.lowercase(Locale.US)
        val hasDocumentRoot = lower.contains("<!doctype") || lower.contains("<html")
        if (hasDocumentRoot) {
            return rawHtml
        }
        return buildString {
            append("<!DOCTYPE html><html><head>")
            append("""<meta charset="UTF-8">""")
            append("""<meta name="viewport" content="width=device-width, initial-scale=1.0">""")
            append("<style>body{font-family:system-ui,-apple-system,sans-serif;padding:16px;line-height:1.55;}</style>")
            append("</head><body>")
            append(rawHtml)
            append("</body></html>")
        }
    }

    fun sanitizePreviewBaseUrl(baseUrl: String?): String {
        val clean = baseUrl?.trim().orEmpty()
        return if (clean.startsWith("https://", ignoreCase = true) ||
            clean.startsWith("http://", ignoreCase = true)
        ) {
            clean
        } else {
            DEFAULT_BASE_URL
        }
    }
}

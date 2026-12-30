package com.mk7lko.ai

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Secure Gemini text client. API key remains on the backend. */
object GeminiBackendService {
    fun generateImage(
        context: android.content.Context,
        backendBaseUrl: String,
        prompt: String,
        sourceImage: android.net.Uri?,
        outputFile: java.io.File,
        model: String = "gemini-3.1-flash-image"
    ): java.io.File {
        require(backendBaseUrl.startsWith("https://")) { "أدخل رابط خادم HTTPS صالحاً." }
        require(prompt.isNotBlank()) { "اكتب وصف الصورة أولاً." }
        val body = JSONObject().put("prompt", prompt).put("model", model)
        if (sourceImage != null) {
            val mime = context.contentResolver.getType(sourceImage) ?: "image/jpeg"
            require(mime in listOf("image/jpeg", "image/png", "image/webp")) {
                "صيغة الصورة المرجعية يجب أن تكون JPG أو PNG أو WEBP."
            }
            val bytes = context.contentResolver.openInputStream(sourceImage)?.use { it.readBytes() }
                ?: throw Exception("تعذر قراءة الصورة المرجعية.")
            require(bytes.size <= 13 * 1024 * 1024) { "حجم الصورة المرجعية كبير جداً." }
            body.put("imageBase64", android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP))
            body.put("mimeType", mime)
        }
        val connection = URL(backendBaseUrl.trimEnd('/') + "/v1/gemini/image")
            .openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 30000
            connection.readTimeout = 180000
            connection.doOutput = true
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val raw = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = try { JSONObject(raw) } catch (_: Exception) {
                throw Exception("استجابة غير مفهومة من خادم الصور (HTTP $status).")
            }
            if (status !in 200..299) {
                val detail = json.optString("details")
                throw Exception(json.optString("error", "فشل توليد الصورة") +
                    if (detail.isNotBlank()) "\\n$detail" else "")
            }
            val encoded = json.optString("imageBase64")
            if (encoded.isBlank()) throw Exception("لم يرجع الخادم صورة.")
            val bytes = android.util.Base64.decode(encoded, android.util.Base64.DEFAULT)
            outputFile.parentFile?.mkdirs()
            outputFile.outputStream().use { it.write(bytes) }
            if (!outputFile.exists() || outputFile.length() == 0L) {
                throw Exception("تعذر حفظ الصورة الناتجة.")
            }
            return outputFile
        } finally {
            connection.disconnect()
        }
    }

    fun generateText(
        backendBaseUrl: String,
        prompt: String,
        model: String = "gemini-2.5-flash"
    ): String {
        require(backendBaseUrl.startsWith("https://")) { "أدخل رابط خادم HTTPS صالحاً." }
        require(prompt.isNotBlank()) { "اكتب الأمر المطلوب أولاً." }
        val connection = URL(backendBaseUrl.trimEnd('/') + "/v1/gemini/text")
            .openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 30000
            connection.readTimeout = 120000
            connection.doOutput = true
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            val body = JSONObject().put("prompt", prompt).put("model", model)
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val raw = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = try { JSONObject(raw) } catch (_: Exception) {
                throw Exception("استجابة غير مفهومة من خادم AI (HTTP $status).")
            }
            if (status !in 200..299) {
                val detail = json.optString("details")
                throw Exception(json.optString("error", "فشل طلب AI") +
                    if (detail.isNotBlank()) "\n$detail" else "")
            }
            return json.optString("text").ifBlank {
                throw Exception("لم يرجع Gemini نتيجة نصية.")
            }
        } finally {
            connection.disconnect()
        }
    }
}

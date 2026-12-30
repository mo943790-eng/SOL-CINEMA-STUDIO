package com.mk7lko.ai

import android.content.Context
import android.net.Uri
import android.util.Base64
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Magic Hour image-to-video client.
 * Call from Dispatchers.IO. The Magic Hour API key stays on the backend.
 */
object MagicHourVideoService {
    private fun request(url: String, method: String, body: JSONObject? = null): JSONObject {
        require(url.startsWith("https://")) { "يجب استخدام عنوان خادم HTTPS آمن." }
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.connectTimeout = 30000
            connection.readTimeout = 120000
            connection.setRequestProperty("Accept", "application/json")
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val raw = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = try { JSONObject(raw) } catch (_: Exception) {
                throw Exception("استجابة غير مفهومة من الخادم (HTTP $status).")
            }
            if (status !in 200..299) {
                throw Exception(json.optString("error", "حدث خطأ HTTP $status"))
            }
            return json
        } finally {
            connection.disconnect()
        }
    }

    fun createFromImage(
        context: Context,
        backendBaseUrl: String,
        imageUri: Uri,
        prompt: String,
        durationSeconds: Int = 3,
        model: String = "minimax-h3",
        resolution: String = "480p",
        audio: Boolean = false
    ): JSONObject {
        require(prompt.isNotBlank()) { "اكتب وصف الحركة أولاً." }
        require(durationSeconds in 1..15) { "المدة يجب أن تكون بين 1 و15 ثانية." }
        val mime = context.contentResolver.getType(imageUri) ?: "image/jpeg"
        require(mime in listOf("image/jpeg", "image/png", "image/webp")) {
            "صيغة الصورة المدعومة: JPG أو PNG أو WEBP."
        }
        val bytes = context.contentResolver.openInputStream(imageUri)?.use { it.readBytes() }
            ?: throw Exception("تعذر قراءة الصورة المختارة.")
        require(bytes.size <= 13 * 1024 * 1024) { "حجم الصورة يتجاوز الحد المسموح." }
        val body = JSONObject().apply {
            put("imageBase64", Base64.encodeToString(bytes, Base64.NO_WRAP))
            put("mimeType", mime)
            put("prompt", prompt)
            put("durationSeconds", durationSeconds)
            put("model", model)
            put("resolution", resolution)
            put("audio", audio)
        }
        return request(
            backendBaseUrl.trimEnd('/') + "/v1/magic-hour/image-to-video",
            "POST",
            body
        )
    }

    fun getVideoStatus(backendBaseUrl: String, projectId: String): JSONObject {
        require(projectId.matches(Regex("[a-zA-Z0-9_-]{5,100}"))) {
            "معرّف مشروع الفيديو غير صالح."
        }
        return request(
            backendBaseUrl.trimEnd('/') + "/v1/magic-hour/video/" + projectId,
            "GET"
        )
    }

    fun getAccount(backendBaseUrl: String): JSONObject {
        return request(
            backendBaseUrl.trimEnd('/') + "/v1/magic-hour/account",
            "GET"
        )
    }

    fun downloadVideo(downloadUrl: String, outputFile: java.io.File): java.io.File {
        require(downloadUrl.startsWith("https://")) { "رابط تنزيل الفيديو غير آمن." }
        val connection = URL(downloadUrl).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 30000
            connection.readTimeout = 120000
            connection.inputStream.use { input ->
                outputFile.outputStream().use { output -> input.copyTo(output) }
            }
            require(outputFile.exists() && outputFile.length() > 0L) {
                "ملف الفيديو الذي تم تنزيله فارغ."
            }
            return outputFile
        } finally {
            connection.disconnect()
        }
    }
}

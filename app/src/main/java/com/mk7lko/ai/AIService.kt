package com.mk7lko.ai

import android.content.Context
import android.net.Uri
import android.util.Base64
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject
import org.json.JSONArray

object AIService {
    fun generateText(config: AIConfig, prompt: String): String {
        require(config.endpoint.startsWith("https://")) { "يجب استخدام اتصال HTTPS آمن" }
        require(config.apiKey.isNotBlank()) { "مفتاح API غير موجود" }
        require(config.model.isNotBlank()) { "اسم النموذج غير موجود" }
        val connection = URL(config.endpoint).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 20000
            connection.readTimeout = 60000
            connection.doOutput = true
            connection.setRequestProperty("Authorization", "Bearer ${config.apiKey}")
            connection.setRequestProperty("Content-Type", "application/json")
            val body = JSONObject().apply {
                put("model", config.model)
                put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
            }
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val response = stream.bufferedReader().use { it.readText() }
            if (status !in 200..299) throw Exception("خطأ الخدمة HTTP $status: $response")
            return JSONObject(response).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content")
        } finally { connection.disconnect() }
    }

    fun generateImage(context: Context, config: AIConfig, prompt: String, sourceImage: Uri?, outputFile: java.io.File): java.io.File {
        require(config.apiKey.isNotBlank()) { "مفتاح Gemini API غير موجود" }
        require(prompt.isNotBlank()) { "اكتب وصف الصورة أولاً" }
        require(outputFile.parentFile?.exists() == true || outputFile.parentFile?.mkdirs() == true) { "تعذر إنشاء مجلد حفظ الصورة" }
        val model = config.model.ifBlank { "gemini-3.1-flash-image" }
        val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
        val parts = JSONArray().put(JSONObject().put("text", "أنشئ صورة وفق التعليمات التالية. إذا أُرفقت صورة مرجعية، عدّلها مع الحفاظ على العناصر التي لم أطلب تغييرها.\n" + prompt))
        if (sourceImage != null) {
            val mime = context.contentResolver.getType(sourceImage) ?: "image/jpeg"
            require(mime == "image/jpeg" || mime == "image/png" || mime == "image/webp" || mime == "image/heic" || mime == "image/heif") { "صيغة الصورة غير مدعومة" }
            val bytes = context.contentResolver.openInputStream(sourceImage)?.use { it.readBytes() } ?: throw Exception("تعذر قراءة الصورة المختارة")
            parts.put(JSONObject().put("inlineData", JSONObject().put("mimeType", mime).put("data", Base64.encodeToString(bytes, Base64.NO_WRAP))))
        }
        val connection = URL(endpoint).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 30000
            connection.readTimeout = 180000
            connection.doOutput = true
            connection.setRequestProperty("x-goog-api-key", config.apiKey)
            connection.setRequestProperty("Content-Type", "application/json")
            val body = JSONObject().put("contents", JSONArray().put(JSONObject().put("parts", parts))).put("generationConfig", JSONObject().put("responseModalities", JSONArray().put("IMAGE")))
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val response = stream.bufferedReader().use { it.readText() }
            if (status !in 200..299) throw Exception("فشل توليد أو تعديل الصورة HTTP $status: $response")
            val candidates = JSONObject(response).optJSONArray("candidates") ?: throw Exception("لم يرجع النموذج أي نتيجة")
            for (i in 0 until candidates.length()) {
                val responseParts = candidates.getJSONObject(i).optJSONObject("content")?.optJSONArray("parts") ?: continue
                for (j in 0 until responseParts.length()) {
                    val inline = responseParts.getJSONObject(j).optJSONObject("inlineData") ?: responseParts.getJSONObject(j).optJSONObject("inline_data") ?: continue
                    val encoded = inline.optString("data")
                    if (encoded.isNotBlank()) {
                        val bytes = Base64.decode(encoded, Base64.DEFAULT)
                        outputFile.outputStream().use { it.write(bytes) }
                        return outputFile
                    }
                }
            }
            throw Exception("لم تُرجع الخدمة بيانات صورة. تحقق من الحصة وإعدادات النموذج.")
        } finally { connection.disconnect() }
    }
}
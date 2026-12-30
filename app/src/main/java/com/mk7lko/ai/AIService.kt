package com.mk7lko.ai

import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject
import org.json.JSONArray

object AIService {

    fun generateText(
        config: AIConfig,
        prompt: String
    ): String {

        require(config.endpoint.startsWith("https://")) {
            "يجب استخدام اتصال HTTPS آمن"
        }

        require(config.apiKey.isNotBlank()) {
            "مفتاح API غير موجود"
        }

        require(config.model.isNotBlank()) {
            "اسم النموذج غير موجود"
        }

        val connection =
            URL(config.endpoint).openConnection() as HttpURLConnection

        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 20000
            connection.readTimeout = 60000
            connection.doOutput = true

            connection.setRequestProperty(
                "Authorization",
                "Bearer ${config.apiKey}"
            )

            connection.setRequestProperty(
                "Content-Type",
                "application/json"
            )

            val body = JSONObject().apply {
                put("model", config.model)
                put(
                    "messages",
                    JSONArray().put(
                        JSONObject()
                            .put("role", "user")
                            .put("content", prompt)
                    )
                )
            }

            connection.outputStream.use {
                it.write(body.toString().toByteArray(Charsets.UTF_8))
            }

            val status = connection.responseCode

            val stream = if (status in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }

            val response = stream.bufferedReader().use {
                it.readText()
            }

            if (status !in 200..299) {
                throw Exception("خطأ الخدمة HTTP $status: $response")
            }

            val json = JSONObject(response)

            return json.getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .getString("content")

        } finally {
            connection.disconnect()
        }
    }
    fun generateImage(config: AIConfig, prompt: String, outputFile: java.io.File): java.io.File {
        require(config.apiKey.isNotBlank()) { "مفتاح Gemini API غير موجود" }
        require(prompt.isNotBlank()) { "اكتب وصف الصورة أولاً" }
        require(outputFile.parentFile?.exists() == true || outputFile.parentFile?.mkdirs() == true) { "تعذر إنشاء مجلد حفظ الصورة" }
        val model = config.model.ifBlank { "gemini-3.1-flash-image" }
        val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
        val connection = URL(endpoint).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 30000
            connection.readTimeout = 180000
            connection.doOutput = true
            connection.setRequestProperty("x-goog-api-key", config.apiKey)
            connection.setRequestProperty("Content-Type", "application/json")
            val body = JSONObject().apply {
                put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", "Generate an image. " + prompt)))) )
                put("generationConfig", JSONObject().put("responseModalities", JSONArray().put("IMAGE")))
            }
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val response = stream.bufferedReader().use { it.readText() }
            if (status !in 200..299) throw Exception("فشل توليد الصورة HTTP $status: $response")
            val candidates = JSONObject(response).optJSONArray("candidates") ?: throw Exception("لم يرجع النموذج أي نتيجة")
            for (i in 0 until candidates.length()) {
                val parts = candidates.getJSONObject(i).optJSONObject("content")?.optJSONArray("parts") ?: continue
                for (j in 0 until parts.length()) {
                    val inline = parts.getJSONObject(j).optJSONObject("inlineData") ?: continue
                    val encoded = inline.optString("data")
                    if (encoded.isNotBlank()) {
                        val bytes = android.util.Base64.decode(encoded, android.util.Base64.DEFAULT)
                        outputFile.outputStream().use { it.write(bytes) }
                        return outputFile
                    }
                }
            }
            throw Exception("لم تُرجع الخدمة بيانات صورة. تحقق من دعم النموذج لتوليد الصور.")
        } finally { connection.disconnect() }
    }

}
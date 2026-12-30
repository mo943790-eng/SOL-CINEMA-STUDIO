package com.mk7lko.ai

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Gemini text requests through the secured MK7LKO backend. */
object GeminiBackendService {
    fun generateText(backendBaseUrl: String, prompt: String, model: String = "gemini-2.5-flash"): String {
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
                throw Exception(json.optString("error", "فشل طلب AI") + if (detail.isNotBlank()) "\\n$detail" else "")
            }
            return json.optString("text").ifBlank { throw Exception("لم يرجع Gemini نتيجة نصية.") }
        } finally {
            connection.disconnect()
        }
    }

    fun checkHealth(backendBaseUrl: String): Boolean {
        require(backendBaseUrl.startsWith("https://")) { "أدخل رابط خادم HTTPS صالحاً." }
        val connection = URL(backendBaseUrl.trimEnd('/') + "/health")
            .openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15000
            connection.readTimeout = 15000
            connection.requestMethod = "GET"
            if (connection.responseCode !in 200..299) return false
            val raw = connection.inputStream.bufferedReader().use { it.readText() }
            return JSONObject(raw).optString("status") == "ok"
        } finally {
            connection.disconnect()
        }
    }
}

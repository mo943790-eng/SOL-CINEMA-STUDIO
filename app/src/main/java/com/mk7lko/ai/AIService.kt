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
}

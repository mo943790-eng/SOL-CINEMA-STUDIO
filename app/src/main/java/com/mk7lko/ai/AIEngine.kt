package com.mk7lko.ai

object AIEngine {

    fun execute(
        config: AIConfig,
        prompt: String
    ): String {

        require(prompt.isNotBlank()) {
            "اكتب الأمر المطلوب أولاً"
        }

        return AIService.generateText(config, prompt)
    }
}

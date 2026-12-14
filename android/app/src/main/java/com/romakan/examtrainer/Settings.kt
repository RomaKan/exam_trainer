package com.romakan.examtrainer

import android.content.Context

/** Настройки хранятся только на телефоне (SharedPreferences). */
data class Settings(
    val openAiKey: String = "",
    val model: String = DEFAULT_MODEL,
    val telegramToken: String = "",
    val telegramChatId: String = "",
    val showExplanation: Boolean = true,
) {
    val isComplete: Boolean
        get() = openAiKey.isNotBlank() && model.isNotBlank() &&
            telegramToken.isNotBlank() && telegramChatId.isNotBlank()

    companion object {
        const val DEFAULT_MODEL = "gpt-6.3-astra"
        private const val PREFS = "settings"

        fun load(context: Context): Settings {
            val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            return Settings(
                openAiKey = p.getString("openai_key", "") ?: "",
                model = p.getString("model", DEFAULT_MODEL) ?: DEFAULT_MODEL,
                telegramToken = p.getString("telegram_token", "") ?: "",
                telegramChatId = p.getString("telegram_chat_id", "") ?: "",
                showExplanation = p.getBoolean("show_explanation", true),
            )
        }

        fun save(context: Context, s: Settings) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString("openai_key", s.openAiKey.trim())
                .putString("model", s.model.trim())
                .putString("telegram_token", s.telegramToken.trim())
                .putString("telegram_chat_id", s.telegramChatId.trim())
                .putBoolean("show_explanation", s.showExplanation)
                .apply()
        }
    }
}

package com.romakan.examtrainer

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class ApiException(message: String) : Exception(message)

object Api {
    private val http = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private const val PROMPT = """Ты помогаешь готовиться к экзамену. На фото вопрос теста и варианты ответа.
Прочитай вопрос и варианты, определи правильный вариант (или несколько, если в вопросе их несколько).

Ответь строго в таком формате:
Строка 1: «Правильный <буква>: <первые три слова этого варианта>».
Если правильных вариантов несколько, по одной такой строке на каждый.
%s
Если на фото нет вопроса с вариантами или текст не читается, напиши одну строку: «Не удалось прочитать вопрос».
Если варианты не помечены буквами, обозначь их A, B, C, D по порядку сверху вниз."""

    private const val EXPLANATION_ON = "Затем пустая строка и одно-два коротких предложения, почему этот ответ верный."
    private const val EXPLANATION_OFF = "Больше ничего не пиши."

    /** Отправляет JPEG в OpenAI Responses API и возвращает текст ответа. */
    suspend fun askAi(jpeg: ByteArray, s: Settings): String = withContext(Dispatchers.IO) {
        val b64 = Base64.encodeToString(jpeg, Base64.NO_WRAP)
        val content = JSONArray()
            .put(JSONObject()
                .put("type", "input_image")
                .put("image_url", "data:image/jpeg;base64,$b64")
                .put("detail", "high"))
            .put(JSONObject().put("type", "input_text").put("text", "Какой ответ правильный?"))
        val body = JSONObject()
            .put("model", s.model)
            .put("instructions", PROMPT.format(if (s.showExplanation) EXPLANATION_ON else EXPLANATION_OFF))
            .put("input", JSONArray().put(JSONObject().put("role", "user").put("content", content)))

        val request = Request.Builder()
            .url("https://api.openai.com/v1/responses")
            .header("Authorization", "Bearer ${s.openAiKey}")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()

        http.newCall(request).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw ApiException(when (resp.code) {
                    401 -> "Неверный ключ OpenAI."
                    404 -> "Модель «${s.model}» не найдена. Поменяйте её в настройках."
                    429 -> "Лимит запросов или закончился баланс OpenAI."
                    else -> "Ошибка OpenAI ${resp.code}: ${errorMessage(text)}"
                })
            }
            extractText(JSONObject(text)).ifBlank { "Пустой ответ, попробуйте ещё раз." }
        }
    }

    /** Отправляет текст в Telegram от имени бота пользователю с указанным ID. */
    suspend fun sendTelegram(message: String, s: Settings) = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("https://api.telegram.org/bot${s.telegramToken}/sendMessage")
            .post(FormBody.Builder()
                .add("chat_id", s.telegramChatId)
                .add("text", message)
                .build())
            .build()
        http.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) {
                val desc = runCatching {
                    JSONObject(resp.body?.string().orEmpty()).optString("description")
                }.getOrDefault("")
                throw ApiException(when (resp.code) {
                    401, 404 -> "Неверный токен Telegram-бота."
                    400, 403 -> "Telegram не может написать на этот ID. Откройте бота и нажмите /start. ($desc)"
                    else -> "Ошибка Telegram ${resp.code}: $desc"
                })
            }
        }
    }

    /** Собирает текст из output[].content[] с типом output_text. */
    private fun extractText(json: JSONObject): String {
        val sb = StringBuilder()
        val output = json.optJSONArray("output") ?: return ""
        for (i in 0 until output.length()) {
            val item = output.getJSONObject(i)
            if (item.optString("type") != "message") continue
            val parts = item.optJSONArray("content") ?: continue
            for (j in 0 until parts.length()) {
                val part = parts.getJSONObject(j)
                if (part.optString("type") == "output_text") sb.append(part.optString("text"))
            }
        }
        return sb.toString().trim()
    }

    private fun errorMessage(body: String): String = runCatching {
        JSONObject(body).getJSONObject("error").getString("message")
    }.getOrDefault(body.take(200))
}

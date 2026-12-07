package com.example.telegram

import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

object TelegramBotClient {

  private const val BASE_URL = "https://api.telegram.org"

  private val client: OkHttpClient by lazy {
    OkHttpClient.Builder()
      .connectTimeout(15, TimeUnit.SECONDS)
      .readTimeout(25, TimeUnit.SECONDS)
      .writeTimeout(25, TimeUnit.SECONDS)
      .build()
  }

  fun botTokenOrNull(): String? =
    BuildConfig.TELEGRAM_BOT_TOKEN
      .trim()
      .takeIf { it.isNotBlank() && !it.startsWith("MY_TELEGRAM_") }

  fun chatIdOrNull(): String? =
    BuildConfig.TELEGRAM_CHAT_ID
      .trim()
      .takeIf { it.isNotBlank() && !it.startsWith("MY_TELEGRAM_") }

  fun isConfigured(): Boolean =
    botTokenOrNull() != null && chatIdOrNull() != null

  fun isRetryableNetworkFailure(error: Throwable?): Boolean =
    error is IOException || error?.cause is IOException

  suspend fun sendHtmlMessage(
    htmlText: String,
    tokenOverride: String? = null,
    chatIdOverride: String? = null,
  ): Result<Long> = withContext(Dispatchers.IO) {
    val token = tokenOverride?.trim()?.takeIf { it.isNotBlank() && !it.startsWith("MY_TELEGRAM_") }
      ?: botTokenOrNull()
      ?: return@withContext Result.failure(
        IllegalStateException("Telegram Bot Token no configurado en Secrets")
      )
    val chatId = chatIdOverride?.trim()?.takeIf { it.isNotBlank() && !it.startsWith("MY_TELEGRAM_") }
      ?: chatIdOrNull()
      ?: return@withContext Result.failure(
        IllegalStateException("Telegram Chat ID no configurado en Secrets")
      )

    val safeText = htmlText.trim().take(4090)
    if (safeText.isBlank()) return@withContext Result.success(0L)

    try {
      val payload = JSONObject().apply {
        put("chat_id", chatId)
        put("text", safeText)
        put("parse_mode", "HTML")
        put("disable_web_page_preview", true)
      }.toString()

      val request = Request.Builder()
        .url("$BASE_URL/bot$token/sendMessage")
        .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
        .build()

      client.newCall(request).execute().use { response ->
        val rawBody = response.body?.string().orEmpty()
        if (!response.isSuccessful) {
          val desc = extractTelegramErrorDescription(rawBody) ?: "HTTP ${response.code}"
          return@withContext Result.failure(IllegalStateException("Telegram error: $desc"))
        }
        val json = runCatching { JSONObject(rawBody) }.getOrNull()
        val ok = json?.optBoolean("ok", true) ?: true
        if (!ok) {
          val desc = extractTelegramErrorDescription(rawBody) ?: "Respuesta inválida de Telegram"
          return@withContext Result.failure(IllegalStateException("Telegram error: $desc"))
        }
        val messageId = json?.optJSONObject("result")?.optLong("message_id", 0L)?.coerceAtLeast(0L) ?: 0L
        Result.success(messageId)
      }
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

  suspend fun editHtmlMessage(
    messageId: Long,
    htmlText: String,
    tokenOverride: String? = null,
    chatIdOverride: String? = null,
  ): Result<Unit> = withContext(Dispatchers.IO) {
    if (messageId <= 0L) return@withContext Result.success(Unit)
    val safeText = htmlText.trim().take(4090)
    if (safeText.isBlank()) return@withContext Result.success(Unit)
    val token = tokenOverride?.trim()?.takeIf { it.isNotBlank() && !it.startsWith("MY_TELEGRAM_") }
      ?: botTokenOrNull()
      ?: return@withContext Result.failure(
        IllegalStateException("Telegram Bot Token no configurado en Secrets")
      )
    val chatId = chatIdOverride?.trim()?.takeIf { it.isNotBlank() && !it.startsWith("MY_TELEGRAM_") }
      ?: chatIdOrNull()
      ?: return@withContext Result.failure(
        IllegalStateException("Telegram Chat ID no configurado en Secrets")
      )

    try {
      val payload = JSONObject().apply {
        put("chat_id", chatId)
        put("message_id", messageId)
        put("text", safeText)
        put("parse_mode", "HTML")
        put("disable_web_page_preview", true)
      }.toString()

      val request = Request.Builder()
        .url("$BASE_URL/bot$token/editMessageText")
        .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
        .build()

      client.newCall(request).execute().use { response ->
        val rawBody = response.body?.string().orEmpty()
        val desc = extractTelegramErrorDescription(rawBody)
        if (!response.isSuccessful) {
          if (desc != null && desc.contains("message is not modified", ignoreCase = true)) {
            return@withContext Result.success(Unit)
          }
          return@withContext Result.failure(IllegalStateException("Telegram error: ${desc ?: "HTTP ${response.code}"}"))
        }
        val ok = runCatching { JSONObject(rawBody).optBoolean("ok", true) }.getOrDefault(true)
        if (!ok) {
          if (desc != null && desc.contains("message is not modified", ignoreCase = true)) {
            return@withContext Result.success(Unit)
          }
          return@withContext Result.failure(IllegalStateException("Telegram error: ${desc ?: "Respuesta inválida de Telegram"}"))
        }
        Result.success(Unit)
      }
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

  suspend fun deleteMessage(
    messageId: Long,
    tokenOverride: String? = null,
    chatIdOverride: String? = null,
  ): Result<Unit> = withContext(Dispatchers.IO) {
    if (messageId <= 0L) return@withContext Result.success(Unit)
    val token = tokenOverride?.trim()?.takeIf { it.isNotBlank() && !it.startsWith("MY_TELEGRAM_") }
      ?: botTokenOrNull()
      ?: return@withContext Result.failure(
        IllegalStateException("Telegram Bot Token no configurado en Secrets")
      )
    val chatId = chatIdOverride?.trim()?.takeIf { it.isNotBlank() && !it.startsWith("MY_TELEGRAM_") }
      ?: chatIdOrNull()
      ?: return@withContext Result.failure(
        IllegalStateException("Telegram Chat ID no configurado en Secrets")
      )

    try {
      val payload = JSONObject().apply {
        put("chat_id", chatId)
        put("message_id", messageId)
      }.toString()

      val request = Request.Builder()
        .url("$BASE_URL/bot$token/deleteMessage")
        .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
        .build()

      client.newCall(request).execute().use { response ->
        val rawBody = response.body?.string().orEmpty()
        val desc = extractTelegramErrorDescription(rawBody)
        if (!response.isSuccessful) {
          if (desc != null && (
              desc.contains("message to delete not found", ignoreCase = true) ||
                desc.contains("message can't be deleted", ignoreCase = true)
              )
          ) {
            return@withContext Result.success(Unit)
          }
          return@withContext Result.failure(IllegalStateException("Telegram error: ${desc ?: "HTTP ${response.code}"}"))
        }
        val ok = runCatching { JSONObject(rawBody).optBoolean("ok", true) }.getOrDefault(true)
        if (!ok) {
          if (desc != null && (
              desc.contains("message to delete not found", ignoreCase = true) ||
                desc.contains("message can't be deleted", ignoreCase = true)
              )
          ) {
            return@withContext Result.success(Unit)
          }
          return@withContext Result.failure(IllegalStateException("Telegram error: ${desc ?: "Respuesta inválida de Telegram"}"))
        }
        Result.success(Unit)
      }
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

  suspend fun sendDocument(
    fileName: String,
    mimeType: String,
    bytes: ByteArray,
    caption: String = "",
    tokenOverride: String? = null,
    chatIdOverride: String? = null,
  ): Result<Unit> = withContext(Dispatchers.IO) {
    val token = tokenOverride?.trim()?.takeIf { it.isNotBlank() && !it.startsWith("MY_TELEGRAM_") }
      ?: botTokenOrNull()
      ?: return@withContext Result.failure(
        IllegalStateException("Telegram Bot Token no configurado en Secrets")
      )
    val chatId = chatIdOverride?.trim()?.takeIf { it.isNotBlank() && !it.startsWith("MY_TELEGRAM_") }
      ?: chatIdOrNull()
      ?: return@withContext Result.failure(
        IllegalStateException("Telegram Chat ID no configurado en Secrets")
      )

    try {
      val bodyBuilder = MultipartBody.Builder()
        .setType(MultipartBody.FORM)
        .addFormDataPart("chat_id", chatId)
        .addFormDataPart(
          "document",
          fileName,
          bytes.toRequestBody(mimeType.toMediaType()),
        )

      val cleanCaption = caption.trim().take(1020)
      if (cleanCaption.isNotBlank()) {
        bodyBuilder.addFormDataPart("caption", cleanCaption)
      }

      val request = Request.Builder()
        .url("$BASE_URL/bot$token/sendDocument")
        .post(bodyBuilder.build())
        .build()

      client.newCall(request).execute().use { response ->
        val rawBody = response.body?.string().orEmpty()
        if (!response.isSuccessful) {
          val desc = extractTelegramErrorDescription(rawBody) ?: "HTTP ${response.code}"
          return@withContext Result.failure(IllegalStateException("Telegram error: $desc"))
        }
        val ok = runCatching { JSONObject(rawBody).optBoolean("ok", true) }.getOrDefault(true)
        if (!ok) {
          val desc = extractTelegramErrorDescription(rawBody) ?: "Respuesta inválida de Telegram"
          return@withContext Result.failure(IllegalStateException("Telegram error: $desc"))
        }
        Result.success(Unit)
      }
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

  private fun extractTelegramErrorDescription(rawBody: String): String? =
    runCatching {
      JSONObject(rawBody).optString("description").trim().takeIf { it.isNotBlank() }
    }.getOrNull()
}

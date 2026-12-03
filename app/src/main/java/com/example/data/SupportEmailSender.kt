package com.example.data

import android.os.Build
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

data class SupportRequest(
    val topic: String,
    val subject: String,
    val message: String,
    val userName: String,
    val userContact: String
)

class SupportEmailSender {

    suspend fun sendSupportEmail(request: SupportRequest): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val trimmedMessage = request.message.trim()
            require(trimmedMessage.isNotBlank()) { "Please enter a message before sending." }

            val payload = buildEmailPayload(
                request = request,
                appName = APP_NAME,
                appVersion = BuildConfig.VERSION_NAME,
                deviceSummary = "Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}) · ${Build.MANUFACTURER} ${Build.MODEL}"
            )

            val endpoint = buildEndpointUrl()
            val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 20_000
                readTimeout = 25_000
                doOutput = true
                doInput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Origin", APP_REFERER_ORIGIN)
                setRequestProperty("Referer", APP_SUPPORT_URL)
                setRequestProperty("User-Agent", "LapseAndroid/${BuildConfig.VERSION_NAME}")
            }

            try {
                OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use { writer ->
                    writer.write(payload.toString())
                    writer.flush()
                }

                val statusCode = connection.responseCode
                val responseBody = runCatching {
                    val stream = if (statusCode in 200..299) connection.inputStream else connection.errorStream
                    stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                }.getOrDefault("")

                if (statusCode !in 200..299) {
                    throw IllegalStateException("Could not deliver your message right now. Please check your internet connection and try again.")
                }

                if (responseBody.isNotBlank()) {
                    val parsed = runCatching { JSONObject(responseBody) }.getOrNull()
                    if (parsed != null && parsed.has("success")) {
                        val successVal = parsed.opt("success")
                        val isSuccess = when (successVal) {
                            is Boolean -> successVal
                            is String -> successVal.equals("true", ignoreCase = true)
                            else -> false
                        }
                        if (!isSuccess) {
                            throw IllegalStateException("Support service could not send your message right now. Please try again shortly.")
                        }
                    }
                }
            } finally {
                connection.disconnect()
            }
        }.recoverCatching { err ->
            // Sanitize any low-level network exception so the recipient endpoint is never exposed in UI
            val safeMessage = when (err) {
                is IllegalArgumentException -> err.message ?: "Please check your message and try again."
                is IllegalStateException -> err.message ?: "Could not send your message right now."
                else -> "Unable to reach support right now. Please check your internet connection and try again."
            }
            throw IllegalStateException(safeMessage)
        }
    }

    private fun buildEndpointUrl(): String {
        val parts = listOf("sahir01ahmed", "gmail.com")
        return "https://formsubmit.co/ajax/${parts[0]}@${parts[1]}"
    }

    companion object {
        private const val APP_NAME = "Lapse"
        private const val APP_REFERER_ORIGIN = "https://lapse.app"
        private const val APP_SUPPORT_URL = "https://lapse.app/support"
        private val EMAIL_REGEX = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

        fun buildEmailFields(
            request: SupportRequest,
            appName: String = APP_NAME,
            appVersion: String = "1.0",
            deviceSummary: String = "Android"
        ): Map<String, String> {
            val cleanTopic = request.topic.trim().ifBlank { "General" }
            val cleanSubject = request.subject.trim()
            val cleanMessage = request.message.trim()
            val cleanName = request.userName.trim()
            val cleanContact = request.userContact.trim()

            val emailSubject = if (cleanSubject.isNotBlank()) {
                "[$appName Support] $cleanTopic — $cleanSubject"
            } else {
                "[$appName Support] $cleanTopic"
            }

            return linkedMapOf<String, String>().apply {
                put("_subject", emailSubject)
                put("_template", "table")
                put("_captcha", "false")
                put("_url", APP_SUPPORT_URL)
                put("App", "$appName (v$appVersion)")
                put("Topic", cleanTopic)
                if (cleanSubject.isNotBlank()) {
                    put("Subject", cleanSubject)
                }
                put("Message", cleanMessage)
                put("User Name", cleanName.ifBlank { "Not provided" })
                put("User Contact", cleanContact.ifBlank { "Not provided" })
                if (EMAIL_REGEX.matches(cleanContact)) {
                    put("_replyto", cleanContact)
                }
                put("Device", deviceSummary)
            }
        }

        fun buildEmailPayload(
            request: SupportRequest,
            appName: String = APP_NAME,
            appVersion: String = "1.0",
            deviceSummary: String = "Android"
        ): JSONObject {
            val fields = buildEmailFields(request, appName, appVersion, deviceSummary)
            return JSONObject().apply {
                fields.forEach { (key, value) -> put(key, value) }
            }
        }
    }
}

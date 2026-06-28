package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.util.Log
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.concurrent.TimeUnit

data class ProviderResponse(
    val content: String,
    val tokensUsed: Int,
    val isMock: Boolean = false
)

class AiProviderService(private val context: Context) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun generateResponse(
        provider: String,
        model: String,
        userApiKey: String?,
        systemPrompt: String,
        history: List<Message>,
        imageUriStr: String? = null
    ): ProviderResponse = withContext(Dispatchers.IO) {
        val effectiveApiKey = userApiKey?.trim()?.ifEmpty { null }
            ?: if (provider.equals("Gemini", ignoreCase = true)) {
                // Default to build config key if not set by user
                try {
                    BuildConfig.GEMINI_API_KEY
                } catch (e: Exception) {
                    ""
                }
            } else {
                null
            }

        // Check if we should fallback to simulation/mock for missing key
        if (effectiveApiKey.isNullOrBlank()) {
            return@withContext generateMockResponse(provider, model, history, "API Key is missing for $provider. Please configure it in Settings.")
        }

        try {
            when (provider.uppercase()) {
                "GEMINI" -> callGemini(model, effectiveApiKey, systemPrompt, history, imageUriStr)
                "OPENAI" -> callOpenAi(model, effectiveApiKey, systemPrompt, history, imageUriStr)
                "ANTHROPIC" -> callAnthropic(model, effectiveApiKey, systemPrompt, history, imageUriStr)
                "DEEPSEEK" -> callDeepSeek(model, effectiveApiKey, systemPrompt, history)
                else -> ProviderResponse("Error: Unsupported provider $provider", 0)
            }
        } catch (e: Exception) {
            Log.e("AiProviderService", "API error for $provider: ${e.message}", e)
            generateMockResponse(provider, model, history, "Error calling $provider API: ${e.localizedMessage}. Falling back to simulation.")
        }
    }

    // --- Gemini Rest API ---
    private suspend fun callGemini(
        model: String,
        apiKey: String,
        systemPrompt: String,
        history: List<Message>,
        imageUriStr: String?
    ): ProviderResponse {
        val cleanModel = when (model) {
            "gemini-flash" -> "gemini-3.5-flash"
            "gemini-pro" -> "gemini-3.1-pro-preview"
            else -> model
        }

        val url = "https://generativelanguage.googleapis.com/v1beta/models/$cleanModel:generateContent?key=$apiKey"

        val root = JSONObject()
        val contentsArray = JSONArray()

        // Handle conversation history
        for (msg in history) {
            val contentObj = JSONObject()
            contentObj.put("role", if (msg.sender == "user") "user" else "model")
            
            val partsArray = JSONArray()
            val partObj = JSONObject()
            partObj.put("text", msg.content)
            partsArray.put(partObj)
            
            contentObj.put("parts", partsArray)
            contentsArray.put(contentObj)
        }

        // Handle image if present for the last message
        if (imageUriStr != null) {
            val lastUserMsgIndex = history.indexOfLast { it.sender == "user" }
            if (lastUserMsgIndex != -1 && lastUserMsgIndex == history.size - 1) {
                // Get Base64
                val base64Data = convertUriToBase64(imageUriStr)
                if (base64Data != null) {
                    val lastContentObj = contentsArray.getJSONObject(lastUserMsgIndex)
                    val partsArray = lastContentObj.getJSONArray("parts")
                    
                    val imagePart = JSONObject()
                    val inlineData = JSONObject()
                    inlineData.put("mimeType", "image/jpeg")
                    inlineData.put("data", base64Data)
                    imagePart.put("inlineData", inlineData)
                    partsArray.put(imagePart)
                }
            }
        }

        root.put("contents", contentsArray)

        // System instructions
        if (systemPrompt.isNotEmpty()) {
            val systemObj = JSONObject()
            val partsArray = JSONArray()
            val partObj = JSONObject()
            partObj.put("text", systemPrompt)
            partsArray.put(partObj)
            systemObj.put("parts", partsArray)
            root.put("systemInstruction", systemObj)
        }

        val requestBody = root.toString().toRequestBody(jsonMediaType)
        val request = Request.Builder()
            .url(url)
            .post(requestBody)
            .build()

        client.newCall(request).execute().use { response ->
            val bodyStr = response.body?.string() ?: ""
            if (!response.isSuccessful) {
                val errorMsg = JSONObject(bodyStr).optJSONObject("error")?.optString("message") ?: "Unknown"
                throw Exception("HTTP ${response.code}: $errorMsg")
            }

            val respJson = JSONObject(bodyStr)
            val text = respJson.getJSONArray("candidates")
                .getJSONObject(0)
                .getJSONObject("content")
                .getJSONArray("parts")
                .getJSONObject(0)
                .getString("text")

            val promptTokens = bodyStr.length / 4 // Simple estimation
            val completionTokens = text.length / 4
            return ProviderResponse(text, promptTokens + completionTokens)
        }
    }

    // --- OpenAI REST API ---
    private suspend fun callOpenAi(
        model: String,
        apiKey: String,
        systemPrompt: String,
        history: List<Message>,
        imageUriStr: String?
    ): ProviderResponse {
        val cleanModel = when (model) {
            "gpt-4o" -> "gpt-4o"
            "gpt-4o-mini" -> "gpt-4o-mini"
            else -> model
        }

        val url = "https://api.openai.com/v1/chat/completions"

        val root = JSONObject()
        root.put("model", cleanModel)
        
        val messagesArray = JSONArray()
        
        if (systemPrompt.isNotEmpty()) {
            val sysObj = JSONObject()
            sysObj.put("role", "system")
            sysObj.put("content", systemPrompt)
            messagesArray.put(sysObj)
        }

        for (msg in history) {
            val msgObj = JSONObject()
            msgObj.put("role", msg.sender)
            
            // If message has an image, OpenAI requires structured content
            if (msg.id == history.lastOrNull()?.id && imageUriStr != null) {
                val contentArray = JSONArray()
                
                val textObj = JSONObject()
                textObj.put("type", "text")
                textObj.put("text", msg.content)
                contentArray.put(textObj)
                
                val base64Data = convertUriToBase64(imageUriStr)
                if (base64Data != null) {
                    val imgObj = JSONObject()
                    imgObj.put("type", "image_url")
                    val urlObj = JSONObject()
                    urlObj.put("url", "data:image/jpeg;base64,$base64Data")
                    imgObj.put("image_url", urlObj)
                    contentArray.put(imgObj)
                }
                
                msgObj.put("content", contentArray)
            } else {
                msgObj.put("content", msg.content)
            }
            messagesArray.put(msgObj)
        }

        root.put("messages", messagesArray)

        val requestBody = root.toString().toRequestBody(jsonMediaType)
        val request = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $apiKey")
            .post(requestBody)
            .build()

        client.newCall(request).execute().use { response ->
            val bodyStr = response.body?.string() ?: ""
            if (!response.isSuccessful) {
                val errorMsg = JSONObject(bodyStr).optJSONObject("error")?.optString("message") ?: "Unknown"
                throw Exception("HTTP ${response.code}: $errorMsg")
            }

            val respJson = JSONObject(bodyStr)
            val text = respJson.getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .getString("content")

            val usage = respJson.optJSONObject("usage")
            val totalTokens = usage?.optInt("total_tokens") ?: (text.length / 4)

            return ProviderResponse(text, totalTokens)
        }
    }

    // --- Anthropic REST API ---
    private suspend fun callAnthropic(
        model: String,
        apiKey: String,
        systemPrompt: String,
        history: List<Message>,
        imageUriStr: String?
    ): ProviderResponse {
        val cleanModel = when (model) {
            "claude-3-5-sonnet" -> "claude-3-5-sonnet-20241022"
            "claude-3-5-haiku" -> "claude-3-5-haiku-20241022"
            else -> model
        }

        val url = "https://api.anthropic.com/v1/messages"

        val root = JSONObject()
        root.put("model", cleanModel)
        root.put("max_tokens", 1024)
        if (systemPrompt.isNotEmpty()) {
            root.put("system", systemPrompt)
        }

        val messagesArray = JSONArray()
        for (msg in history) {
            val msgObj = JSONObject()
            // Anthropic roles must be strictly "user" or "assistant"
            val role = if (msg.sender == "user") "user" else "assistant"
            msgObj.put("role", role)

            if (msg.id == history.lastOrNull()?.id && imageUriStr != null) {
                val contentArray = JSONArray()
                
                val base64Data = convertUriToBase64(imageUriStr)
                if (base64Data != null) {
                    val imgObj = JSONObject()
                    imgObj.put("type", "image")
                    val sourceObj = JSONObject()
                    sourceObj.put("type", "base64")
                    sourceObj.put("media_type", "image/jpeg")
                    sourceObj.put("data", base64Data)
                    imgObj.put("source", sourceObj)
                    contentArray.put(imgObj)
                }

                val textObj = JSONObject()
                textObj.put("type", "text")
                textObj.put("text", msg.content)
                contentArray.put(textObj)

                msgObj.put("content", contentArray)
            } else {
                msgObj.put("content", msg.content)
            }
            messagesArray.put(msgObj)
        }
        root.put("messages", messagesArray)

        val requestBody = root.toString().toRequestBody(jsonMediaType)
        val request = Request.Builder()
            .url(url)
            .addHeader("x-api-key", apiKey)
            .addHeader("anthropic-version", "2023-06-01")
            .post(requestBody)
            .build()

        client.newCall(request).execute().use { response ->
            val bodyStr = response.body?.string() ?: ""
            if (!response.isSuccessful) {
                val errorMsg = JSONObject(bodyStr).optJSONObject("error")?.optString("message") ?: "Unknown"
                throw Exception("HTTP ${response.code}: $errorMsg")
            }

            val respJson = JSONObject(bodyStr)
            val text = respJson.getJSONArray("content")
                .getJSONObject(0)
                .getString("text")

            val usage = respJson.optJSONObject("usage")
            val inputTokens = usage?.optInt("input_tokens") ?: 0
            val outputTokens = usage?.optInt("output_tokens") ?: 0

            return ProviderResponse(text, inputTokens + outputTokens)
        }
    }

    // --- DeepSeek REST API ---
    private suspend fun callDeepSeek(
        model: String,
        apiKey: String,
        systemPrompt: String,
        history: List<Message>
    ): ProviderResponse {
        val cleanModel = when (model) {
            "deepseek-chat" -> "deepseek-chat"
            "deepseek-coder" -> "deepseek-coder"
            else -> model
        }

        // DeepSeek is OpenAI compatible!
        val url = "https://api.deepseek.com/chat/completions"

        val root = JSONObject()
        root.put("model", cleanModel)
        
        val messagesArray = JSONArray()
        
        if (systemPrompt.isNotEmpty()) {
            val sysObj = JSONObject()
            sysObj.put("role", "system")
            sysObj.put("content", systemPrompt)
            messagesArray.put(sysObj)
        }

        for (msg in history) {
            val msgObj = JSONObject()
            msgObj.put("role", msg.sender)
            msgObj.put("content", msg.content)
            messagesArray.put(msgObj)
        }

        root.put("messages", messagesArray)

        val requestBody = root.toString().toRequestBody(jsonMediaType)
        val request = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $apiKey")
            .post(requestBody)
            .build()

        client.newCall(request).execute().use { response ->
            val bodyStr = response.body?.string() ?: ""
            if (!response.isSuccessful) {
                val errorMsg = JSONObject(bodyStr).optJSONObject("error")?.optString("message") ?: "Unknown"
                throw Exception("HTTP ${response.code}: $errorMsg")
            }

            val respJson = JSONObject(bodyStr)
            val text = respJson.getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .getString("content")

            val usage = respJson.optJSONObject("usage")
            val totalTokens = usage?.optInt("total_tokens") ?: (text.length / 4)

            return ProviderResponse(text, totalTokens)
        }
    }

    // --- Simulated/Fallback response generation ---
    private suspend fun generateMockResponse(
        provider: String,
        model: String,
        history: List<Message>,
        prefixMsg: String
    ): ProviderResponse {
        // Yield thread
        delay(1000)
        val userPrompt = history.lastOrNull { it.sender == "user" }?.content ?: ""
        
        val content = """
            |$prefixMsg
            |
            |### 💻 Simulated Output (${provider} - $model)
            |
            |This is a beautifully styled markdown simulator to demonstrate the **ZYANX** premium UI features. Here is what you asked:
            |
            |*"$userPrompt"*
            |
            |Here is some simulated code demonstrating syntax highlighting:
            |```kotlin
            |// Custom state container for Zyanx Messages
            |data class Message(
            |    val role: String,
            |    val content: String,
            |    val timestamp: Long = System.currentTimeMillis()
            |)
            |```
            |
            |Let me know if you would like to enter a real **$provider API Key** in the settings panel to make real live requests!
        """.trimMargin()

        return ProviderResponse(content, content.length / 4, isMock = true)
    }

    // --- Helper to convert URI to Base64 ---
    private fun convertUriToBase64(uriStr: String): String? {
        return try {
            val uri = Uri.parse(uriStr)
            val inputStream: InputStream? = context.contentResolver.openInputStream(uri)
            val originalBitmap = BitmapFactory.decodeStream(inputStream)
            inputStream?.close()

            if (originalBitmap == null) return null

            // Resize the bitmap to avoid OOM or payload size limit (max 800 width)
            val scale = 800f / Math.max(originalBitmap.width, originalBitmap.height)
            val scaledBitmap = if (scale < 1.0f) {
                val w = (originalBitmap.width * scale).toInt()
                val h = (originalBitmap.height * scale).toInt()
                Bitmap.createScaledBitmap(originalBitmap, w, h, true)
            } else {
                originalBitmap
            }

            val outputStream = ByteArrayOutputStream()
            scaledBitmap.compress(Bitmap.CompressFormat.JPEG, 70, outputStream)
            val byteArray = outputStream.toByteArray()
            Base64.encodeToString(byteArray, Base64.NO_WRAP)
        } catch (e: Exception) {
            Log.e("AiProviderService", "Error converting image to Base64", e)
            null
        }
    }
}

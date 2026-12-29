package com.example.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

class BackendBuildClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()
) {
    fun isValidHttpUrl(url: String): Boolean =
        url.startsWith("http://", ignoreCase = true) || url.startsWith("https://", ignoreCase = true)

    suspend fun checkBackendHealth(baseUrl: String): BackendHealthStatus =
        withContext(Dispatchers.IO) {
            val trimmed = baseUrl.trim().trimEnd('/')
            if (trimmed.isBlank()) {
                return@withContext BackendHealthStatus(
                    connected = false,
                    statusMessage = "Client-side exports active"
                )
            }
            if (!isValidHttpUrl(trimmed)) {
                return@withContext BackendHealthStatus(
                    connected = false,
                    statusMessage = "Invalid backend URL (use http:// or https://)"
                )
            }
            try {
                val request = Request.Builder()
                    .url("$trimmed/api/health")
                    .get()
                    .build()
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        return@withContext BackendHealthStatus(
                            connected = false,
                            statusMessage = "Backend returned HTTP ${response.code}"
                        )
                    }
                    val body = response.body?.string().orEmpty()
                    val json = JSONObject(body)
                    val androidReady = json.optBoolean("androidSdkAvailable", false)
                    val gradleVer = json.optString("gradleVersion").takeIf { it.isNotBlank() }
                    val javaVer = json.optString("javaVersion").takeIf { it.isNotBlank() }
                    val missingArr = json.optJSONArray("missing")
                    val missingList = buildList {
                        if (missingArr != null) {
                            for (i in 0 until missingArr.length()) {
                                val item = missingArr.optString(i).trim()
                                if (item.isNotBlank()) add(item)
                            }
                        }
                    }
                    BackendHealthStatus(
                        connected = true,
                        aiConnected = json.optBoolean("aiConnected", false),
                        aiProvider = json.optString("aiProvider").takeIf { it.isNotBlank() },
                        androidSdkAvailable = androidReady,
                        gradleVersion = gradleVer,
                        javaVersion = javaVer,
                        authRequired = json.optBoolean("authRequired", false),
                        iosRunnerConfigured = json.optBoolean("iosRunnerConfigured", false),
                        statusMessage = if (androidReady) {
                            val details = listOfNotNull(
                                gradleVer?.let { "Gradle $it" },
                                javaVer?.let { "JDK $it" }
                            ).joinToString(" • ")
                            if (details.isNotBlank()) {
                                "Build runner ready • $details"
                            } else {
                                "Build runner connected • Android SDK ready"
                            }
                        } else if (missingList.isNotEmpty()) {
                            "Runner missing: ${missingList.joinToString(", ")}"
                        } else {
                            "Backend connected • Android SDK not detected"
                        }
                    )
                }
            } catch (e: Exception) {
                BackendHealthStatus(
                    connected = false,
                    statusMessage = "Build runner unreachable: ${e.localizedMessage ?: "connection error"}"
                )
            }
        }

    suspend fun callOllama(
        config: AiEngineConfig,
        systemPrompt: String,
        userMessage: String
    ): GeneratedAppPayload = withContext(Dispatchers.IO) {
        val base = config.ollamaUrl.trim().trimEnd('/')
        require(isValidHttpUrl(base)) { "Ollama URL must start with http:// or https://" }
        val payload = JSONObject().apply {
            put("model", config.ollamaModel.trim())
            put("stream", false)
            put("format", "json")
            put("options", JSONObject().apply {
                put("num_predict", 16384)
            })
            put("messages", JSONArray().apply {
                put(JSONObject().put("role", "system").put("content", systemPrompt))
                put(JSONObject().put("role", "user").put("content", userMessage))
            })
        }
        val req = Request.Builder()
            .url("$base/api/chat")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        httpClient.newCall(req).execute().use { res ->
            val body = res.body?.string().orEmpty()
            if (!res.isSuccessful) throw IllegalStateException("Ollama HTTP ${res.code}: ${body.take(180)}")
            val content = JSONObject(body).optJSONObject("message")?.optString("content").orEmpty()
            parseExternalJsonPayload(content)
        }
    }

    suspend fun callOpenAiCompat(
        config: AiEngineConfig,
        systemPrompt: String,
        userMessage: String
    ): GeneratedAppPayload = withContext(Dispatchers.IO) {
        val endpoint = config.customEndpoint.trim()
        require(isValidHttpUrl(endpoint)) { "Endpoint URL must start with http:// or https://" }
        val payload = JSONObject().apply {
            put("model", config.customModel.trim())
            put("max_tokens", 16384)
            put("messages", JSONArray().apply {
                put(JSONObject().put("role", "system").put("content", systemPrompt))
                put(JSONObject().put("role", "user").put("content", userMessage))
            })
        }
        val builder = Request.Builder()
            .url(endpoint)
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
        if (config.customApiKey.isNotBlank()) {
            builder.addHeader("Authorization", "Bearer ${config.customApiKey.trim()}")
        }
        httpClient.newCall(builder.build()).execute().use { res ->
            val body = res.body?.string().orEmpty()
            if (!res.isSuccessful) throw IllegalStateException("Endpoint HTTP ${res.code}: ${body.take(180)}")
            val root = JSONObject(body)
            val firstChoice = root.optJSONArray("choices")?.optJSONObject(0)
            val finishReason = firstChoice?.optString("finish_reason").orEmpty()
            if (finishReason.equals("length", ignoreCase = true)) {
                throw IllegalStateException("External AI response hit token limit (finish_reason=length). Try Built-in Gemini AI for automatic multi-stage continuation.")
            }
            val content = firstChoice?.optJSONObject("message")?.optString("content").orEmpty()
            parseExternalJsonPayload(content)
        }
    }

    suspend fun callFreecodeBackendGenerate(
        baseUrl: String,
        platform: TargetPlatform,
        prompt: String
    ): GeneratedAppPayload = withContext(Dispatchers.IO) {
        val base = baseUrl.trim().trimEnd('/')
        require(isValidHttpUrl(base)) { "Backend URL must start with http:// or https://" }
        val payload = JSONObject().apply {
            put("prompt", prompt)
            put("platform", platform.id)
        }
        val req = Request.Builder()
            .url("$base/api/ai/generate")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        httpClient.newCall(req).execute().use { res ->
            val body = res.body?.string().orEmpty()
            if (!res.isSuccessful) throw IllegalStateException("Backend HTTP ${res.code}: ${body.take(180)}")
            parseExternalJsonPayload(body)
        }
    }

    suspend fun callFreecodeBackendChat(
        baseUrl: String,
        systemPrompt: String,
        userMessage: String
    ): GeneratedAppPayload = withContext(Dispatchers.IO) {
        val base = baseUrl.trim().trimEnd('/')
        require(isValidHttpUrl(base)) { "Backend URL must start with http:// or https://" }
        val payload = JSONObject().apply {
            put("messages", JSONArray().apply {
                put(JSONObject().put("role", "system").put("content", systemPrompt))
                put(JSONObject().put("role", "user").put("content", userMessage))
            })
        }
        val req = Request.Builder()
            .url("$base/api/ai/chat")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        httpClient.newCall(req).execute().use { res ->
            val body = res.body?.string().orEmpty()
            if (!res.isSuccessful) throw IllegalStateException("Backend HTTP ${res.code}: ${body.take(180)}")
            val content = JSONObject(body).optString("content")
            parseExternalJsonPayload(content)
        }
    }

    /**
     * Triggers a real Android Gradle APK/AAB compile on the connected Freecode SDK build service.
     * Sends a genuine Android Studio-compatible Gradle project generated by [AndroidProjectGenerator],
     * streams live 5-stage progress updates + Gradle logs via SSE, and returns the verified download URL
     * ONLY after the service confirms a real compiled binary was produced.
     */
    suspend fun triggerAndroidBackendBuild(
        baseUrl: String,
        authToken: String,
        project: AppProject,
        format: AndroidBuildFormat,
        onStage: (ApkBuildStage, String, Float) -> Unit,
        onLog: (String) -> Unit
    ): Result<String> = withContext(Dispatchers.IO) {
        val base = baseUrl.trim().trimEnd('/')
        if (!isValidHttpUrl(base)) {
            return@withContext Result.failure(
                IllegalArgumentException("Configure a valid build server URL starting with http:// or https://")
            )
        }

        val validation = CodeValidator.validateApp(project.indexHtml, project.stylesCss, project.appJs)
        if (!validation.isValid) {
            return@withContext Result.failure(
                IllegalStateException("Cannot build incomplete project. Fix validation errors first: ${validation.summary()}")
            )
        }

        try {
            onStage(ApkBuildStage.PREPARING, "Generating Android Studio Gradle project...", 0.1f)
            val androidProject = AndroidProjectGenerator.generate(project)
            onLog("[Android] Configured package ${androidProject.applicationId} (${androidProject.files.size} Gradle project files)")

            val filesObj = JSONObject().apply {
                androidProject.files.forEach { (k, v) -> put(k, v) }
            }
            val payload = JSONObject().apply {
                put("projectName", androidProject.appName)
                put("appName", androidProject.appName)
                put("applicationId", androidProject.applicationId)
                put("platform", project.platform)
                put("format", format.id)
                put("files", filesObj)
            }

            val reqBuilder = Request.Builder()
                .url("$base/api/builds/android")
                .addHeader("Accept", "text/event-stream, application/json")
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            if (authToken.isNotBlank()) {
                reqBuilder.addHeader("Authorization", "Bearer ${authToken.trim()}")
            }

            onLog("[Build Service] Uploading project to $base/api/builds/android...")

            httpClient.newCall(reqBuilder.build()).execute().use { res ->
                val contentType = res.header("Content-Type").orEmpty().lowercase()
                if (!res.isSuccessful) {
                    val errText = res.body?.string().orEmpty().take(360)
                    val friendly = try {
                        JSONObject(errText).optString("error").ifBlank { errText }
                    } catch (_: Exception) {
                        errText
                    }
                    return@withContext Result.failure(
                        IllegalStateException(
                            "Build service rejected job (HTTP ${res.code}): ${friendly.ifBlank { "No error details returned." }}"
                        )
                    )
                }

                if ("text/event-stream" in contentType) {
                    val source = res.body?.charStream()?.buffered()
                        ?: return@withContext Result.failure(IllegalStateException("Build service returned an empty SSE stream."))
                    var downloadUrl: String? = null
                    var buildError: String? = null
                    var lastStage = ApkBuildStage.PREPARING
                    source.forEachLine { rawLine ->
                        val line = rawLine.trim()
                        if (!line.startsWith("data:")) return@forEachLine
                        val data = line.removePrefix("data:").trim()
                        if (data.isBlank() || data == "[DONE]") return@forEachLine
                        try {
                            val event = JSONObject(data)
                            val logMsg = event.optString("log")
                                .ifBlank { event.optString("message") }
                                .ifBlank { event.optString("line") }
                            if (logMsg.isNotBlank()) onLog(logMsg)

                            val rawStage = event.optString("stage")
                            val parsedStage = ApkBuildStage.fromServerStage(rawStage)
                                ?: inferStageFromGradleLine(logMsg, lastStage)
                            val progress = event.optDouble("progress", -1.0)
                                .takeIf { it in 0.0..1.0 }
                                ?.toFloat()
                                ?: defaultProgressForStage(parsedStage)
                            if (parsedStage.stepNumber >= lastStage.stepNumber || parsedStage != lastStage) {
                                lastStage = parsedStage
                                if (parsedStage != ApkBuildStage.COMPLETED) {
                                    onStage(
                                        parsedStage,
                                        logMsg.take(90).ifBlank { parsedStage.label },
                                        progress
                                    )
                                }
                            }

                            val err = event.optString("error")
                            if (err.isNotBlank() || event.optString("status").equals("failed", ignoreCase = true)) {
                                buildError = err.ifBlank { logMsg.ifBlank { "Gradle build runner reported failure." } }
                            }
                            val rawUrl = event.optString("downloadUrl")
                                .ifBlank { event.optString("artifactUrl") }
                            if (rawUrl.isNotBlank()) {
                                downloadUrl = resolveArtifactUrl(base, rawUrl)
                            }
                        } catch (_: Exception) {
                            onLog(data)
                            val inferred = inferStageFromGradleLine(data, lastStage)
                            if (inferred != lastStage && inferred != ApkBuildStage.COMPLETED) {
                                lastStage = inferred
                                onStage(inferred, data.take(90), defaultProgressForStage(inferred))
                            }
                        }
                    }
                    if (!buildError.isNullOrBlank()) {
                        return@withContext Result.failure(IllegalStateException(buildError!!))
                    }
                    val resolved = downloadUrl
                        ?: return@withContext Result.failure(
                            IllegalStateException("Build stream ended without returning a compiled artifact URL.")
                        )
                    Result.success(resolved)
                } else {
                    val body = res.body?.string().orEmpty()
                    val json = JSONObject(body)
                    val err = json.optString("error")
                    if (err.isNotBlank() || json.optString("status").equals("failed", ignoreCase = true)) {
                        return@withContext Result.failure(
                            IllegalStateException(err.ifBlank { "Build service reported a failed compilation." })
                        )
                    }
                    val logMsg = json.optString("message")
                    if (logMsg.isNotBlank()) onLog(logMsg)
                    val rawUrl = json.optString("downloadUrl")
                        .ifBlank { json.optString("artifactUrl") }
                    if (rawUrl.isBlank()) {
                        return@withContext Result.failure(
                            IllegalStateException("Build service response did not include a compiled artifact URL.")
                        )
                    }
                    onStage(ApkBuildStage.SIGNING, "Compiled artifact ready for download", 0.9f)
                    Result.success(resolveArtifactUrl(base, rawUrl))
                }
            }
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException("Android build request failed: ${e.localizedMessage ?: "network error"}")
            )
        }
    }

    suspend fun downloadArtifactToUri(
        context: Context,
        downloadUrl: String,
        authToken: String,
        verifyApkHeader: Boolean,
        targetUri: Uri,
        onLog: (String) -> Unit
    ): Result<Long> = withContext(Dispatchers.IO) {
        if (!isValidHttpUrl(downloadUrl)) {
            return@withContext Result.failure(IllegalArgumentException("Invalid artifact download URL."))
        }
        try {
            onLog("[Download] Streaming compiled binary from build service...")
            val reqBuilder = Request.Builder().url(downloadUrl).get()
            if (authToken.isNotBlank() && !downloadUrl.contains("token=")) {
                reqBuilder.addHeader("Authorization", "Bearer ${authToken.trim()}")
            }
            httpClient.newCall(reqBuilder.build()).execute().use { res ->
                if (!res.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("Artifact download failed (HTTP ${res.code}).")
                    )
                }
                val body = res.body ?: return@withContext Result.failure(
                    IllegalStateException("Artifact response body was empty.")
                )
                var totalBytes = 0L
                val header = ByteArray(4)
                var headerRead = 0
                val outputStream = context.contentResolver.openOutputStream(targetUri)
                    ?: return@withContext Result.failure(IOException("Could not open destination file for writing."))
                outputStream.use { out ->
                    body.byteStream().use { input ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            if (headerRead < 4) {
                                val copyLen = minOf(4 - headerRead, read)
                                System.arraycopy(buffer, 0, header, headerRead, copyLen)
                                headerRead += copyLen
                            }
                            out.write(buffer, 0, read)
                            totalBytes += read
                        }
                    }
                    out.flush()
                }
                if (totalBytes == 0L) {
                    return@withContext Result.failure(
                        IllegalStateException("Downloaded artifact file was empty (0 bytes).")
                    )
                }
                if (verifyApkHeader) {
                    val isZipApk = headerRead == 4 &&
                        header[0] == 0x50.toByte() &&
                        header[1] == 0x4B.toByte() &&
                        header[2] == 0x03.toByte() &&
                        header[3] == 0x04.toByte()
                    if (!isZipApk) {
                        return@withContext Result.failure(
                            IllegalStateException("Downloaded file failed APK integrity verification (invalid package header).")
                        )
                    }
                }
                Result.success(totalBytes)
            }
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException("Failed saving APK to device: ${e.localizedMessage ?: "I/O error"}")
            )
        }
    }

    private fun inferStageFromGradleLine(line: String, fallback: ApkBuildStage): ApkBuildStage {
        val lower = line.lowercase()
        return when {
            "downloading" in lower || "resolve" in lower || "checkdebugaarmetadata" in lower || "processdebugresources" in lower ->
                if (fallback == ApkBuildStage.PREPARING) ApkBuildStage.DEPENDENCIES else fallback
            "compiledebugkotlin" in lower || "compiledebugjava" in lower || "dexbuilderdebug" in lower || "mergedexdebug" in lower ->
                ApkBuildStage.COMPILING
            "validatesigningdebug" in lower || "packagedebug" in lower || "zipalign" in lower || "apksigner" in lower ->
                ApkBuildStage.SIGNING
            else -> fallback
        }
    }

    private fun defaultProgressForStage(stage: ApkBuildStage): Float = when (stage) {
        ApkBuildStage.PREPARING -> 0.14f
        ApkBuildStage.DEPENDENCIES -> 0.34f
        ApkBuildStage.COMPILING -> 0.62f
        ApkBuildStage.SIGNING -> 0.86f
        ApkBuildStage.COMPLETED -> 1f
    }

    private fun resolveArtifactUrl(baseUrl: String, rawUrl: String): String {
        val trimmed = rawUrl.trim()
        return if (isValidHttpUrl(trimmed)) trimmed else "${baseUrl.trimEnd('/')}/${trimmed.trimStart('/')}"
    }

    private fun parseExternalJsonPayload(rawText: String): GeneratedAppPayload {
        var cleaned = rawText.trim()
        if (cleaned.startsWith("```json", ignoreCase = true)) {
            cleaned = cleaned.removePrefix("```json").removePrefix("```JSON")
        } else if (cleaned.startsWith("```")) {
            cleaned = cleaned.removePrefix("```")
        }
        if (cleaned.endsWith("```")) {
            cleaned = cleaned.removeSuffix("```")
        }
        val first = cleaned.indexOf('{')
        val last = cleaned.lastIndexOf('}')
        if (first < 0 || last <= first) {
            throw IllegalStateException("Endpoint did not return a valid JSON object.")
        }
        val json = JSONObject(cleaned.substring(first, last + 1))
        val html = json.optString("indexHtml").ifBlank {
            json.optJSONObject("files")?.optString("index.html").orEmpty()
        }
        if (html.isBlank()) throw IllegalStateException("AI output was missing indexHtml.")
        return GeneratedAppPayload(
            name = json.optString("name", "Untitled App").ifBlank { "Untitled App" },
            summary = json.optString("summary", "Generated application"),
            indexHtml = html,
            stylesCss = json.optString("stylesCss").ifBlank {
                json.optJSONObject("files")?.optString("styles.css").orEmpty()
            },
            appJs = json.optString("appJs").ifBlank {
                json.optJSONObject("files")?.optString("app.js").orEmpty()
            }
        )
    }
}

package com.example.data

import android.content.Context
import android.net.Uri
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.FinishReason
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseStoppedException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "AiGeneratorRepo"

private const val PRIMARY_MODEL_NAME = "gemini-4-hydrogen"
private const val FALLBACK_MODEL_NAME = "gemini-3.5-flash-lite"

private const val PLAN_MAX_OUTPUT_TOKENS = 4096
private const val CODE_MAX_OUTPUT_TOKENS = 32768

private const val PRIMARY_TIMEOUT_MS = 45_000L
private const val FALLBACK_TIMEOUT_MS = 50_000L
private const val MAX_STAGE_RETRIES = 2
private const val MAX_CONTINUATIONS = 3
private const val TAIL_CONTEXT_CHARS = 1800

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

private data class JsModulePlan(
    val fileName: String,
    val responsibility: String
)

private data class AppBlueprint(
    val name: String,
    val summary: String,
    val features: List<String>,
    val palette: String,
    val jsModules: List<JsModulePlan>
)

private data class RefinementPlan(
    val updatedName: String,
    val updatedSummary: String,
    val filesToUpdate: List<String>,
    val changePlan: String
)

private data class StreamOutcome(
    val text: String,
    val hitMaxTokens: Boolean
)

class AiGeneratorRepository(
    private val backendClient: BackendBuildClient = BackendBuildClient(),
    private val githubBuildClient: GitHubActionsBuildClient = GitHubActionsBuildClient()
) {
    private val blueprintSchema = Schema.obj(
        properties = mapOf(
            "name" to Schema.string(description = "Short, clean app name (2-4 words)"),
            "summary" to Schema.string(description = "One concise sentence describing what the app does"),
            "palette" to Schema.string(description = "Color theme direction, e.g. dark obsidian with violet and cyan accents"),
            "features" to Schema.array(
                items = Schema.string(description = "Concise feature description"),
                description = "4 to 6 concrete interactive features"
            ),
            "jsModules" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "fileName" to Schema.string(description = "Short module name like state.js or ui.js"),
                        "responsibility" to Schema.string(description = "Concise responsibility of this module")
                    )
                ),
                description = "2 or 3 small JavaScript modules separating state/storage and UI/events"
            )
        )
    )

    private val refinementPlanSchema = Schema.obj(
        properties = mapOf(
            "updatedName" to Schema.string(description = "Updated or existing app name"),
            "updatedSummary" to Schema.string(description = "Updated or existing one-sentence summary"),
            "filesToUpdate" to Schema.array(
                items = Schema.string(description = "One of: indexHtml, stylesCss, appJs"),
                description = "ONLY the files that truly need edits to fulfill the user request"
            ),
            "changePlan" to Schema.string(description = "Clear concise plan of exact edits to apply")
        )
    )

    private fun plannerSystemPrompt(): String = """
        You are Freecode AI, a senior app architect.
        Produce clean, minimal JSON blueprints that split applications into small, maintainable files and modules.
        Keep plans concise and practical for an offline-ready mobile-first Capacitor/WebView app.
        Never include source code in blueprint JSON.
    """.trimIndent()

    private fun codeSystemPrompt(): String = """
        You are Freecode AI, a senior frontend engineer building complete, responsive, mobile-first apps compatible with Capacitor for Android, iPhone, and desktop web.
        Output rules (CRITICAL):
        - Return ONLY the raw source code for the requested file or module.
        - Do NOT wrap output in markdown code fences (no triple backticks).
        - Do NOT include JSON wrapping or conversational explanations before/after code.
        - Use clean, complete, bug-free code runnable offline inside a sandboxed WebView.
        - No paid external APIs, fake login gates, or broken external image URLs. Use crisp inline SVG or CSS visuals.
        - For JavaScript modules, write plain classic browser JavaScript (no ES import/export keywords) so concatenated modules share scope cleanly inside app.js.
        - If continuing a previous truncated response, emit ONLY the remaining code starting right after the provided tail snippet. Never repeat already-generated code.
    """.trimIndent()

    private fun jsonModelConfig(schema: Schema, level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = schema
        maxOutputTokens = PLAN_MAX_OUTPUT_TOKENS
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun codeModelConfig(level: ThinkingLevel) = generationConfig {
        maxOutputTokens = CODE_MAX_OUTPUT_TOKENS
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val blueprintPrimaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL_NAME,
            generationConfig = jsonModelConfig(blueprintSchema, ThinkingLevel.LOW),
            systemInstruction = content { text(plannerSystemPrompt()) }
        )
    }

    private val blueprintFallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL_NAME,
            generationConfig = jsonModelConfig(blueprintSchema, ThinkingLevel.MINIMAL),
            systemInstruction = content { text(plannerSystemPrompt()) }
        )
    }

    private val refinePlanPrimaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL_NAME,
            generationConfig = jsonModelConfig(refinementPlanSchema, ThinkingLevel.LOW),
            systemInstruction = content { text(plannerSystemPrompt()) }
        )
    }

    private val refinePlanFallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL_NAME,
            generationConfig = jsonModelConfig(refinementPlanSchema, ThinkingLevel.MINIMAL),
            systemInstruction = content { text(plannerSystemPrompt()) }
        )
    }

    private val codePrimaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL_NAME,
            generationConfig = codeModelConfig(ThinkingLevel.LOW),
            systemInstruction = content { text(codeSystemPrompt()) }
        )
    }

    private val codeFallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL_NAME,
            generationConfig = codeModelConfig(ThinkingLevel.MINIMAL),
            systemInstruction = content { text(codeSystemPrompt()) }
        )
    }

    private fun externalSystemPrompt(platform: TargetPlatform): String = """
        You are Freecode AI, a senior full-stack app generator.
        Generate a complete, responsive, mobile-first application for ${platform.label} (${platform.id}) compatible with Capacitor.
        Return ONLY valid JSON with keys: name, summary, indexHtml, stylesCss, appJs.
        Ensure indexHtml links styles.css and app.js, and all files are complete and untruncated.
    """.trimIndent()

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in message }
        }
        return false
    }

    private fun isMaxTokensStop(e: Throwable): Boolean {
        if (e is ResponseStoppedException) {
            val finishReason = e.response.candidates.firstOrNull()?.finishReason
            if (finishReason == FinishReason.MAX_TOKENS) return true
        }
        return e.message.orEmpty().contains("MAX_TOKENS", ignoreCase = true)
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    private suspend fun streamCodeAttempt(
        model: GenerativeModel,
        prompt: String,
        onChars: (Int) -> Unit
    ): StreamOutcome {
        val buffer = StringBuilder()
        var hitMaxTokens = false
        try {
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onChars(buffer.length)
                }
                val finishReason = chunk.candidates.firstOrNull()?.finishReason
                if (finishReason == FinishReason.MAX_TOKENS) {
                    hitMaxTokens = true
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (isMaxTokensStop(e)) {
                Log.w(TAG, "Stage hit MAX_TOKENS after ${buffer.length} chars; preserving partial output for continuation")
                hitMaxTokens = true
            } else {
                throw e
            }
        }
        return StreamOutcome(text = buffer.toString(), hitMaxTokens = hitMaxTokens)
    }

    /**
     * Generates a single code file or module with automatic retry on transient errors AND
     * automatic multi-turn continuation if the response stops at MAX_TOKENS or fails truncation checks.
     * Existing completed content is ALWAYS preserved and never overwritten.
     */
    private suspend fun generateCodeWithContinuation(
        stageLabel: String,
        initialPrompt: String,
        validator: (String) -> CodeValidationResult,
        onUpdate: (GenerationStageStatus, String) -> Unit
    ): String {
        var accumulated = ""
        var hitMaxTokens = false
        var initialSucceeded = false
        var lastError: Exception? = null

        for (attempt in 0..MAX_STAGE_RETRIES) {
            try {
                if (attempt > 0) {
                    onUpdate(
                        GenerationStageStatus.RETRYING,
                        "Retrying $stageLabel (attempt ${attempt + 1}/${MAX_STAGE_RETRIES + 1})..."
                    )
                    delay(1000L * attempt)
                } else {
                    onUpdate(GenerationStageStatus.ACTIVE, "Generating $stageLabel...")
                }

                val outcome = runWithFallback(codePrimaryModel, codeFallbackModel) { model ->
                    streamCodeAttempt(model, initialPrompt) { chars ->
                        onUpdate(GenerationStageStatus.ACTIVE, "Writing $stageLabel ($chars chars)...")
                    }
                }
                val cleaned = CodeValidator.stripCodeFences(outcome.text)
                if (cleaned.isNotBlank()) {
                    accumulated = cleaned
                    hitMaxTokens = outcome.hitMaxTokens
                    initialSucceeded = true
                    break
                } else {
                    lastError = IllegalStateException("$stageLabel returned empty output.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                Log.w(TAG, "Stage '$stageLabel' attempt ${attempt + 1} failed", e)
                if (e is ServerException && !isTransientAiFailure(e)) {
                    throw e
                }
            }
        }

        if (!initialSucceeded) {
            throw lastError ?: IllegalStateException("Failed to generate $stageLabel.")
        }

        var continuationCount = 0
        while (continuationCount < MAX_CONTINUATIONS) {
            val validation = validator(accumulated)
            val needsMore = hitMaxTokens || validation.looksTruncated
            if (!needsMore) break

            continuationCount++
            val reason = if (hitMaxTokens) "token limit reached" else validation.issues.firstOrNull() ?: "incomplete output"
            onUpdate(
                GenerationStageStatus.CONTINUING,
                "Continuing $stageLabel ($continuationCount/$MAX_CONTINUATIONS — $reason)..."
            )
            Log.i(TAG, "Auto-continuing '$stageLabel' #$continuationCount because: $reason (len=${accumulated.length})")

            val tail = accumulated.takeLast(TAIL_CONTEXT_CHARS)
            val continuePrompt = """
                The previous generation of $stageLabel stopped early ($reason).
                Here is the exact END of the code already written and saved (DO NOT repeat it):
                <<<EXISTING_TAIL
                $tail
                EXISTING_TAIL>>>

                Original task summary:
                ${initialPrompt.take(700)}

                CRITICAL INSTRUCTIONS:
                - Continue writing strictly from the exact character immediately after EXISTING_TAIL.
                - Do NOT repeat, restart, or rewrite any already-completed code.
                - Complete all remaining functions, tags, braces, and closing statements cleanly.
                - Return raw code only with NO markdown fences.
            """.trimIndent()

            var contChunk = ""
            var contMaxTokens = false
            var contError: Exception? = null
            for (retry in 0..MAX_STAGE_RETRIES) {
                try {
                    if (retry > 0) delay(900L * retry)
                    val outcome = runWithFallback(codePrimaryModel, codeFallbackModel) { model ->
                        streamCodeAttempt(model, continuePrompt) { chars ->
                            onUpdate(
                                GenerationStageStatus.CONTINUING,
                                "Continuing $stageLabel (+$chars chars)..."
                            )
                        }
                    }
                    contChunk = outcome.text
                    contMaxTokens = outcome.hitMaxTokens
                    contError = null
                    break
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    contError = e
                    Log.w(TAG, "Continuation retry $retry failed for '$stageLabel'", e)
                    if (e is ServerException && !isTransientAiFailure(e)) break
                }
            }

            if (contError != null) {
                Log.w(TAG, "Stopping continuation for '$stageLabel' due to error", contError)
                break
            }

            val merged = CodeValidator.stitchWithoutOverlap(accumulated, contChunk)
            if (merged.length == accumulated.length) {
                Log.w(TAG, "Continuation for '$stageLabel' added no new content")
                break
            }
            accumulated = merged
            hitMaxTokens = contMaxTokens
        }

        return accumulated
    }

    private suspend fun runJsonStage(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        stageLabel: String,
        prompt: String,
        onUpdate: (GenerationStageStatus, String) -> Unit
    ): JSONObject {
        var lastError: Exception? = null
        for (attempt in 0..MAX_STAGE_RETRIES) {
            try {
                if (attempt > 0) {
                    onUpdate(
                        GenerationStageStatus.RETRYING,
                        "Retrying $stageLabel (${attempt + 1}/${MAX_STAGE_RETRIES + 1})..."
                    )
                    delay(900L * attempt)
                } else {
                    onUpdate(GenerationStageStatus.ACTIVE, "Running $stageLabel...")
                }
                val jsonText = runWithFallback(primary, fallback) { model ->
                    val buffer = StringBuilder()
                    model.generateContentStream(prompt).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) buffer.append(delta)
                    }
                    buffer.toString()
                }
                if (jsonText.isBlank()) {
                    throw IllegalStateException("$stageLabel returned an empty JSON response.")
                }
                return JSONObject(jsonText)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                Log.w(TAG, "JSON stage '$stageLabel' attempt ${attempt + 1} failed", e)
                if (e is ServerException && !isTransientAiFailure(e)) {
                    throw e
                }
            }
        }
        throw lastError ?: IllegalStateException("$stageLabel failed.")
    }

    suspend fun generateApp(
        config: AiEngineConfig,
        platform: TargetPlatform,
        ideaPrompt: String,
        onProgress: (GenerationProgress) -> Unit
    ): Result<GeneratedAppPayload> {
        return try {
            val result = when (config.mode) {
                AiEngineMode.FIREBASE_GEMINI -> generateAppMultiStageGemini(platform, ideaPrompt, onProgress)
                AiEngineMode.OLLAMA -> runExternalGenerateWithValidation(
                    label = "Ollama (${config.ollamaModel})",
                    onProgress = onProgress
                ) {
                    backendClient.callOllama(
                        config,
                        externalSystemPrompt(platform),
                        "Target platform: ${platform.label}. Build this app: $ideaPrompt"
                    )
                }
                AiEngineMode.OPENAI_COMPAT -> runExternalGenerateWithValidation(
                    label = config.customModel,
                    onProgress = onProgress
                ) {
                    backendClient.callOpenAiCompat(
                        config,
                        externalSystemPrompt(platform),
                        "Target platform: ${platform.label}. Build this app: $ideaPrompt"
                    )
                }
                AiEngineMode.BACKEND -> runExternalGenerateWithValidation(
                    label = "Freecode Backend",
                    onProgress = onProgress
                ) {
                    backendClient.callFreecodeBackendGenerate(config.backendBaseUrl, platform, ideaPrompt)
                }
            }
            Result.success(result)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "App generation timed out", e)
            Result.failure(Exception("Generation timed out on a stage. Please retry or simplify the prompt."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "App generation failed", e)
            Result.failure(e)
        }
    }

    private suspend fun generateAppMultiStageGemini(
        platform: TargetPlatform,
        ideaPrompt: String,
        onProgress: (GenerationProgress) -> Unit
    ): GeneratedAppPayload {
        // Initialize initial pipeline steps (module steps are refined right after Stage 1 blueprint)
        val steps = mutableListOf(
            GenerationStageStep("plan", "Architecture blueprint", GenerationStageStatus.PENDING),
            GenerationStageStep("html", "index.html layout", GenerationStageStatus.PENDING),
            GenerationStageStep("css", "styles.css theme", GenerationStageStatus.PENDING),
            GenerationStageStep("js_0", "state.js module", GenerationStageStatus.PENDING),
            GenerationStageStep("js_1", "app.js module", GenerationStageStatus.PENDING),
            GenerationStageStep("validate", "Code validation", GenerationStageStatus.PENDING)
        )

        fun emit(stageIndex: Int, status: GenerationStageStatus, detail: String, activeStepId: String) {
            val idx = steps.indexOfFirst { it.id == activeStepId }
            if (idx >= 0) {
                steps[idx] = steps[idx].copy(status = status, detail = detail)
            }
            val doneCount = steps.count { it.status == GenerationStageStatus.DONE }
            val fraction = ((doneCount + if (status == GenerationStageStatus.DONE) 0f else 0.45f) / steps.size.toFloat())
                .coerceIn(0.05f, 1f)
            onProgress(
                GenerationProgress(
                    title = "Building ${platform.shortLabel} App",
                    currentStage = (stageIndex + 1).coerceAtMost(steps.size),
                    totalStages = steps.size,
                    stageLabel = steps.getOrNull(idx)?.label ?: "Generating",
                    detail = detail,
                    progressFraction = fraction,
                    steps = steps.toList()
                )
            )
        }

        // Stage 1: Blueprint JSON (small & fast, maxOutputTokens = 4096)
        val blueprintJson = runJsonStage(
            primary = blueprintPrimaryModel,
            fallback = blueprintFallbackModel,
            stageLabel = "architecture blueprint",
            prompt = """
                Plan a clean, complete ${platform.label} (${platform.id}) app for:
                $ideaPrompt

                Break the JavaScript into 2 or 3 small, focused classic-browser modules:
                - Example 2-module plan: state.js (data model, localStorage, helpers), app.js (rendering & event wiring)
                - Example 3-module plan for larger apps: state.js (data/storage), components.js (DOM render helpers), app.js (events & startup)
            """.trimIndent()
        ) { status, detail -> emit(0, status, detail, "plan") }

        val blueprint = parseBlueprint(blueprintJson, ideaPrompt)
        emit(0, GenerationStageStatus.DONE, "${blueprint.name} • ${blueprint.jsModules.size} JS modules", "plan")

        // Replace JS module steps with actual blueprint module names while preserving completed "plan"
        val planStep = steps.first()
        steps.clear()
        steps.add(planStep)
        steps.add(GenerationStageStep("html", "index.html layout", GenerationStageStatus.PENDING))
        steps.add(GenerationStageStep("css", "styles.css theme", GenerationStageStatus.PENDING))
        blueprint.jsModules.forEachIndexed { i, mod ->
            steps.add(GenerationStageStep("js_$i", mod.fileName, GenerationStageStatus.PENDING))
        }
        steps.add(GenerationStageStep("validate", "Code validation", GenerationStageStatus.PENDING))

        val featureSummary = blueprint.features.joinToString("\n") { "- $it" }

        // Stage 2: index.html (preserved once completed)
        val htmlPrompt = """
            Build ONLY the complete `index.html` file for "${blueprint.name}" (${platform.label}).
            Summary: ${blueprint.summary}
            Color palette: ${blueprint.palette}
            Features:
            $featureSummary

            Requirements:
            - Full HTML5 document (`<!DOCTYPE html>`, `<html>`, `<head>`, `<body>`, `</html>`).
            - Include `<meta name="viewport" content="width=device-width, initial-scale=1.0">`.
            - Reference `<link rel="stylesheet" href="styles.css">` and `<script src="app.js" defer></script>`.
            - Use semantic, accessible markup with clear IDs and class names for styling and JS binding.
            - Keep markup crisp, responsive, and mobile-first.
        """.trimIndent()

        var completedHtml = generateCodeWithContinuation(
            stageLabel = "index.html",
            initialPrompt = htmlPrompt,
            validator = { CodeValidator.validateHtml(it) }
        ) { status, detail -> emit(1, status, detail, "html") }
        emit(1, GenerationStageStatus.DONE, "${completedHtml.length} chars", "html")

        // Stage 3: styles.css (preserved once completed)
        val htmlContextForCss = completedHtml.take(5500)
        val cssPrompt = """
            Build ONLY the complete `styles.css` file for "${blueprint.name}" (${platform.label}).
            Color palette: ${blueprint.palette}
            Design goals: Modern, high-contrast mobile-first responsive CSS, polished spacing, touch-friendly controls (>= 44px height), smooth transitions, clean cards and buttons.

            Style the exact IDs and classes present in this index.html:
            $htmlContextForCss
        """.trimIndent()

        var completedCss = generateCodeWithContinuation(
            stageLabel = "styles.css",
            initialPrompt = cssPrompt,
            validator = { CodeValidator.validateCss(it) }
        ) { status, detail -> emit(2, status, detail, "css") }
        emit(2, GenerationStageStatus.DONE, "${completedCss.length} chars", "css")

        // Stage 4: Modular JavaScript (each module generated separately and preserved in order)
        val completedModules = linkedMapOf<String, String>()
        val moduleSignatures = mutableListOf<String>()

        blueprint.jsModules.forEachIndexed { index, module ->
            val stepId = "js_$index"
            val stageIdx = 3 + index
            val priorContext = if (moduleSignatures.isEmpty()) {
                "This is the first module."
            } else {
                "Already-completed modules (available globally in the same script scope — DO NOT redefine their functions or variables):\n" +
                    moduleSignatures.joinToString("\n\n")
            }

            val isLast = index == blueprint.jsModules.lastIndex
            val modulePrompt = """
                Write ONLY the JavaScript code for module `${module.fileName}` of "${blueprint.name}".
                Module responsibility: ${module.responsibility}
                All app features:
                $featureSummary

                HTML structure to bind to:
                ${completedHtml.take(5500)}

                $priorContext

                Requirements:
                - Write plain classic browser JavaScript (NO `import`/`export` statements).
                - Real interactive functionality with `localStorage` persistence where useful.
                - Use safe DOM helpers (`textContent` for user text where possible, guard missing elements).
                - ${if (isLast) "Initialize the app on DOMContentLoaded / immediately at the end of this module." else "Provide clean reusable functions/state constants for subsequent modules."}
            """.trimIndent()

            val moduleCode = generateCodeWithContinuation(
                stageLabel = module.fileName,
                initialPrompt = modulePrompt,
                validator = { CodeValidator.validateJs(it) }
            ) { status, detail -> emit(stageIdx, status, detail, stepId) }

            completedModules[module.fileName] = moduleCode
            moduleSignatures.add(extractModuleSignatureSummary(module.fileName, moduleCode))
            emit(stageIdx, GenerationStageStatus.DONE, "${moduleCode.length} chars", stepId)
        }

        var completedJs = stitchModules(completedModules)

        // Stage 5: Validate everything & repair ONLY failing files (never overwrite already-valid files!)
        val validateIdx = steps.lastIndex
        emit(validateIdx, GenerationStageStatus.ACTIVE, "Checking syntax, tags, and braces...", "validate")
        var report = CodeValidator.validateApp(completedHtml, completedCss, completedJs)

        if (!report.isValid) {
            Log.w(TAG, "Initial validation found issues: ${report.summary()}")
            if (!report.html.isValid) {
                emit(validateIdx, GenerationStageStatus.RETRYING, "Repairing index.html...", "validate")
                completedHtml = repairFile(
                    fileName = "index.html",
                    currentContent = completedHtml,
                    issues = report.html.issues,
                    validator = { CodeValidator.validateHtml(it) },
                    onUpdate = { s, d -> emit(validateIdx, s, d, "validate") }
                )
            }
            if (!report.css.isValid) {
                emit(validateIdx, GenerationStageStatus.RETRYING, "Repairing styles.css...", "validate")
                completedCss = repairFile(
                    fileName = "styles.css",
                    currentContent = completedCss,
                    issues = report.css.issues,
                    validator = { CodeValidator.validateCss(it) },
                    onUpdate = { s, d -> emit(validateIdx, s, d, "validate") }
                )
            }
            if (!report.js.isValid) {
                emit(validateIdx, GenerationStageStatus.RETRYING, "Repairing app.js...", "validate")
                completedJs = repairFile(
                    fileName = "app.js",
                    currentContent = completedJs,
                    issues = report.js.issues,
                    validator = { CodeValidator.validateJs(it) },
                    onUpdate = { s, d -> emit(validateIdx, s, d, "validate") }
                )
            }
            report = CodeValidator.validateApp(completedHtml, completedCss, completedJs)
        }

        if (!report.isValid) {
            emit(validateIdx, GenerationStageStatus.FAILED, "Validation failed: ${report.failingFiles().joinToString()}", "validate")
            throw IllegalStateException("Generated code failed validation (${report.summary()}). Please retry.")
        }

        emit(validateIdx, GenerationStageStatus.DONE, "All files verified complete", "validate")

        return GeneratedAppPayload(
            name = blueprint.name,
            summary = blueprint.summary,
            indexHtml = completedHtml,
            stylesCss = completedCss,
            appJs = completedJs
        )
    }

    suspend fun refineApp(
        config: AiEngineConfig,
        project: AppProject,
        instruction: String,
        onProgress: (GenerationProgress) -> Unit
    ): Result<GeneratedAppPayload> {
        return try {
            val result = when (config.mode) {
                AiEngineMode.FIREBASE_GEMINI -> refineAppMultiStageGemini(project, instruction, onProgress)
                AiEngineMode.OLLAMA -> runExternalGenerateWithValidation(
                    label = "Ollama (${config.ollamaModel})",
                    onProgress = onProgress
                ) {
                    val prompt = buildExternalRefinePrompt(project, instruction)
                    backendClient.callOllama(config, externalSystemPrompt(project.platformEnum()), prompt)
                }
                AiEngineMode.OPENAI_COMPAT -> runExternalGenerateWithValidation(
                    label = config.customModel,
                    onProgress = onProgress
                ) {
                    val prompt = buildExternalRefinePrompt(project, instruction)
                    backendClient.callOpenAiCompat(config, externalSystemPrompt(project.platformEnum()), prompt)
                }
                AiEngineMode.BACKEND -> runExternalGenerateWithValidation(
                    label = "Freecode Backend",
                    onProgress = onProgress
                ) {
                    val prompt = buildExternalRefinePrompt(project, instruction)
                    backendClient.callFreecodeBackendChat(
                        config.backendBaseUrl,
                        externalSystemPrompt(project.platformEnum()),
                        prompt
                    )
                }
            }
            Result.success(result)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "App refinement timed out", e)
            Result.failure(Exception("Refinement timed out. Your previous project was preserved."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "App refinement failed", e)
            Result.failure(e)
        }
    }

    private suspend fun refineAppMultiStageGemini(
        project: AppProject,
        instruction: String,
        onProgress: (GenerationProgress) -> Unit
    ): GeneratedAppPayload {
        val steps = mutableListOf(
            GenerationStageStep("plan", "Edit plan", GenerationStageStatus.PENDING),
            GenerationStageStep("apply", "Applying edits", GenerationStageStatus.PENDING),
            GenerationStageStep("validate", "Code validation", GenerationStageStatus.PENDING)
        )

        fun emit(stageIndex: Int, status: GenerationStageStatus, detail: String, stepId: String) {
            val idx = steps.indexOfFirst { it.id == stepId }
            if (idx >= 0) steps[idx] = steps[idx].copy(status = status, detail = detail)
            val doneCount = steps.count { it.status == GenerationStageStatus.DONE }
            val fraction = ((doneCount + if (status == GenerationStageStatus.DONE) 0f else 0.45f) / steps.size.toFloat())
                .coerceIn(0.05f, 1f)
            onProgress(
                GenerationProgress(
                    title = "Refining \"${project.name}\"",
                    currentStage = (stageIndex + 1).coerceAtMost(steps.size),
                    totalStages = steps.size,
                    stageLabel = steps.getOrNull(idx)?.label ?: "Refining",
                    detail = detail,
                    progressFraction = fraction,
                    steps = steps.toList()
                )
            )
        }

        // Stage 1: Plan ONLY the files that need edits so untouched files are preserved verbatim
        val planJson = runJsonStage(
            primary = refinePlanPrimaryModel,
            fallback = refinePlanFallbackModel,
            stageLabel = "edit plan",
            prompt = """
                Existing app: "${project.name}" (${project.platformEnum().label})
                Summary: ${project.summary}
                indexHtml size: ${project.indexHtml.length} chars
                stylesCss size: ${project.stylesCss.length} chars
                appJs size: ${project.appJs.length} chars

                Requested edit: $instruction

                Choose ONLY the files among ["indexHtml", "stylesCss", "appJs"] that need to be changed.
            """.trimIndent()
        ) { status, detail -> emit(0, status, detail, "plan") }

        val plan = parseRefinementPlan(planJson, project)
        emit(0, GenerationStageStatus.DONE, "Updating ${plan.filesToUpdate.joinToString()}", "plan")

        // Rebuild step list to reflect exact files being updated
        val planStep = steps.first()
        steps.clear()
        steps.add(planStep)
        plan.filesToUpdate.forEach { key ->
            val label = when (key) {
                "indexHtml" -> "index.html"
                "stylesCss" -> "styles.css"
                else -> "app.js"
            }
            steps.add(GenerationStageStep(key, "Update $label", GenerationStageStatus.PENDING))
        }
        steps.add(GenerationStageStep("validate", "Code validation", GenerationStageStatus.PENDING))

        // Preserve untouched files verbatim
        var updatedHtml = project.indexHtml
        var updatedCss = project.stylesCss
        var updatedJs = project.appJs

        plan.filesToUpdate.forEachIndexed { idx, fileKey ->
            val stageIdx = 1 + idx
            when (fileKey) {
                "indexHtml" -> {
                    val prompt = """
                        Update ONLY `index.html` for "${plan.updatedName}".
                        Requested change: $instruction
                        Change plan: ${plan.changePlan}
                        Keep all existing working structure intact while applying the edit.

                        Current index.html:
                        $updatedHtml
                    """.trimIndent()
                    updatedHtml = generateCodeWithContinuation(
                        stageLabel = "index.html",
                        initialPrompt = prompt,
                        validator = { CodeValidator.validateHtml(it) }
                    ) { status, detail -> emit(stageIdx, status, detail, "indexHtml") }
                    emit(stageIdx, GenerationStageStatus.DONE, "${updatedHtml.length} chars", "indexHtml")
                }

                "stylesCss" -> {
                    val prompt = """
                        Update ONLY `styles.css` for "${plan.updatedName}".
                        Requested change: $instruction
                        Change plan: ${plan.changePlan}
                        Ensure all selectors match index.html and existing styles remain cohesive.

                        Current index.html (reference):
                        ${updatedHtml.take(5000)}

                        Current styles.css:
                        $updatedCss
                    """.trimIndent()
                    updatedCss = generateCodeWithContinuation(
                        stageLabel = "styles.css",
                        initialPrompt = prompt,
                        validator = { CodeValidator.validateCss(it) }
                    ) { status, detail -> emit(stageIdx, status, detail, "stylesCss") }
                    emit(stageIdx, GenerationStageStatus.DONE, "${updatedCss.length} chars", "stylesCss")
                }

                "appJs" -> {
                    val prompt = """
                        Update ONLY `app.js` for "${plan.updatedName}".
                        Requested change: $instruction
                        Change plan: ${plan.changePlan}
                        Preserve existing features and module structure while cleanly implementing the requested edit.

                        Current index.html (reference):
                        ${updatedHtml.take(5000)}

                        Current app.js:
                        $updatedJs
                    """.trimIndent()
                    updatedJs = generateCodeWithContinuation(
                        stageLabel = "app.js",
                        initialPrompt = prompt,
                        validator = { CodeValidator.validateJs(it) }
                    ) { status, detail -> emit(stageIdx, status, detail, "appJs") }
                    emit(stageIdx, GenerationStageStatus.DONE, "${updatedJs.length} chars", "appJs")
                }
            }
        }

        // Validate final app; repair ONLY failing files
        val validateIdx = steps.lastIndex
        emit(validateIdx, GenerationStageStatus.ACTIVE, "Validating updated files...", "validate")
        var report = CodeValidator.validateApp(updatedHtml, updatedCss, updatedJs)
        if (!report.isValid) {
            if (!report.html.isValid && "indexHtml" in plan.filesToUpdate) {
                updatedHtml = repairFile("index.html", updatedHtml, report.html.issues, { CodeValidator.validateHtml(it) }) { s, d ->
                    emit(validateIdx, s, d, "validate")
                }
            }
            if (!report.css.isValid && "stylesCss" in plan.filesToUpdate) {
                updatedCss = repairFile("styles.css", updatedCss, report.css.issues, { CodeValidator.validateCss(it) }) { s, d ->
                    emit(validateIdx, s, d, "validate")
                }
            }
            if (!report.js.isValid && "appJs" in plan.filesToUpdate) {
                updatedJs = repairFile("app.js", updatedJs, report.js.issues, { CodeValidator.validateJs(it) }) { s, d ->
                    emit(validateIdx, s, d, "validate")
                }
            }
            report = CodeValidator.validateApp(updatedHtml, updatedCss, updatedJs)
        }

        if (!report.isValid) {
            emit(validateIdx, GenerationStageStatus.FAILED, "Validation failed", "validate")
            throw IllegalStateException("Updated code failed validation (${report.summary()}). Your previous version was kept unchanged.")
        }

        emit(validateIdx, GenerationStageStatus.DONE, "All files verified", "validate")

        return GeneratedAppPayload(
            name = plan.updatedName,
            summary = plan.updatedSummary,
            indexHtml = updatedHtml,
            stylesCss = updatedCss,
            appJs = updatedJs
        )
    }

    private suspend fun repairFile(
        fileName: String,
        currentContent: String,
        issues: List<String>,
        validator: (String) -> CodeValidationResult,
        onUpdate: (GenerationStageStatus, String) -> Unit
    ): String {
        val currentValidation = validator(currentContent)
        // If it looks truncated, continue from the end without overwriting completed code!
        if (currentValidation.looksTruncated && currentContent.length > 100) {
            val tail = currentContent.takeLast(TAIL_CONTEXT_CHARS)
            val contPrompt = """
                The file `$fileName` is incomplete. Validation issues: ${issues.joinToString("; ")}.
                Here is the exact END of the existing file (DO NOT repeat it):
                <<<EXISTING_TAIL
                $tail
                EXISTING_TAIL>>>

                Emit ONLY the remaining code needed to properly finish and close `$fileName`. Raw code only, no markdown fences.
            """.trimIndent()
            val outcome = runWithFallback(codePrimaryModel, codeFallbackModel) { model ->
                streamCodeAttempt(model, contPrompt) { chars ->
                    onUpdate(GenerationStageStatus.CONTINUING, "Completing $fileName (+$chars chars)...")
                }
            }
            val merged = CodeValidator.stitchWithoutOverlap(currentContent, outcome.text)
            if (validator(merged).isValid) return merged
        }

        // Otherwise run a focused repair pass preserving intent
        val repairPrompt = """
            Fix the following validation errors in `$fileName` while keeping all working features intact:
            Errors: ${issues.joinToString("; ")}

            Return the complete, corrected `$fileName` raw code only (NO markdown fences):
            $currentContent
        """.trimIndent()
        return generateCodeWithContinuation(
            stageLabel = "$fileName (repair)",
            initialPrompt = repairPrompt,
            validator = validator,
            onUpdate = onUpdate
        )
    }

    private suspend fun runExternalGenerateWithValidation(
        label: String,
        onProgress: (GenerationProgress) -> Unit,
        call: suspend () -> GeneratedAppPayload
    ): GeneratedAppPayload {
        val steps = listOf(
            GenerationStageStep("request", "Contact $label", GenerationStageStatus.ACTIVE),
            GenerationStageStep("validate", "Validate output", GenerationStageStatus.PENDING)
        )
        onProgress(
            GenerationProgress(
                title = "Generating with $label",
                currentStage = 1,
                totalStages = 2,
                stageLabel = "Contact $label",
                detail = "Generating application files...",
                progressFraction = 0.35f,
                steps = steps
            )
        )
        var lastError: Exception? = null
        var payload: GeneratedAppPayload? = null
        for (attempt in 0..MAX_STAGE_RETRIES) {
            try {
                if (attempt > 0) {
                    delay(1000L * attempt)
                    onProgress(
                        GenerationProgress(
                            title = "Generating with $label",
                            currentStage = 1,
                            totalStages = 2,
                            stageLabel = "Retrying $label",
                            detail = "Attempt ${attempt + 1}/${MAX_STAGE_RETRIES + 1}...",
                            progressFraction = 0.35f,
                            steps = listOf(
                                steps[0].copy(status = GenerationStageStatus.RETRYING),
                                steps[1]
                            )
                        )
                    )
                }
                payload = call()
                break
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
            }
        }
        val result = payload ?: throw (lastError ?: IllegalStateException("$label generation failed."))

        onProgress(
            GenerationProgress(
                title = "Generating with $label",
                currentStage = 2,
                totalStages = 2,
                stageLabel = "Validating code",
                detail = "Checking HTML, CSS, and JS completeness...",
                progressFraction = 0.85f,
                steps = listOf(
                    steps[0].copy(status = GenerationStageStatus.DONE),
                    steps[1].copy(status = GenerationStageStatus.ACTIVE)
                )
            )
        )
        val validation = CodeValidator.validateApp(result.indexHtml, result.stylesCss, result.appJs)
        if (!validation.isValid) {
            throw IllegalStateException("External AI returned incomplete/invalid code (${validation.summary()}). Try Built-in Gemini AI for automatic multi-stage continuation.")
        }
        return result
    }

    private fun buildExternalRefinePrompt(project: AppProject, instruction: String): String {
        val snapshot = JSONObject().apply {
            put("name", project.name)
            put("summary", project.summary)
            put("indexHtml", project.indexHtml)
            put("stylesCss", project.stylesCss)
            put("appJs", project.appJs)
        }.toString()
        return """
            Current ${project.platformEnum().label} project JSON:
            $snapshot

            Requested edit: $instruction
            Return the complete updated JSON with name, summary, indexHtml, stylesCss, appJs.
        """.trimIndent()
    }

    private fun parseBlueprint(json: JSONObject, fallbackPrompt: String): AppBlueprint {
        val name = json.optString("name").trim().ifBlank { "Freecode App" }
        val summary = json.optString("summary").trim().ifBlank {
            fallbackPrompt.take(120).ifBlank { "Interactive mobile-first application" }
        }
        val palette = json.optString("palette").trim().ifBlank {
            "modern high-contrast dark slate with violet and electric blue accents"
        }
        val features = mutableListOf<String>()
        val featArr = json.optJSONArray("features")
        if (featArr != null) {
            for (i in 0 until featArr.length()) {
                val item = featArr.optString(i).trim()
                if (item.isNotBlank()) features.add(item)
            }
        }
        if (features.isEmpty()) {
            features.add("Complete interactive UI matching the user prompt")
            features.add("Client-side state persistence with localStorage")
        }

        val modules = mutableListOf<JsModulePlan>()
        val modArr = json.optJSONArray("jsModules")
        if (modArr != null) {
            for (i in 0 until minOf(modArr.length(), 3)) {
                val obj = modArr.optJSONObject(i) ?: continue
                val fileName = obj.optString("fileName").trim().ifBlank { "module_${i + 1}.js" }
                val responsibility = obj.optString("responsibility").trim().ifBlank { "App logic" }
                modules.add(JsModulePlan(fileName, responsibility))
            }
        }
        if (modules.size < 2) {
            modules.clear()
            modules.add(JsModulePlan("state.js", "Data model, localStorage load/save helpers, and utility functions"))
            modules.add(JsModulePlan("app.js", "DOM rendering, event listeners, interactive actions, and startup"))
        }

        return AppBlueprint(
            name = name,
            summary = summary,
            features = features,
            palette = palette,
            jsModules = modules
        )
    }

    private fun parseRefinementPlan(json: JSONObject, project: AppProject): RefinementPlan {
        val updatedName = json.optString("updatedName").trim().ifBlank { project.name }
        val updatedSummary = json.optString("updatedSummary").trim().ifBlank { project.summary }
        val changePlan = json.optString("changePlan").trim().ifBlank { "Apply requested edits cleanly" }
        val validKeys = setOf("indexHtml", "stylesCss", "appJs")
        val files = linkedSetOf<String>()
        val arr = json.optJSONArray("filesToUpdate")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val key = arr.optString(i).trim()
                if (key in validKeys) files.add(key)
            }
        }
        if (files.isEmpty()) {
            files.add("indexHtml")
            files.add("appJs")
        }
        return RefinementPlan(
            updatedName = updatedName,
            updatedSummary = updatedSummary,
            filesToUpdate = files.toList(),
            changePlan = changePlan
        )
    }

    private fun extractModuleSignatureSummary(fileName: String, code: String): String {
        val declarations = Regex("""(?:^|\n)\s*(?:function|const|let|var|class)\s+([A-Za-z_$][\w$]*)""")
            .findAll(code)
            .map { it.groupValues[1] }
            .distinct()
            .take(20)
            .toList()
        return if (declarations.isNotEmpty()) {
            "Module `$fileName` defines: ${declarations.joinToString(", ")}"
        } else {
            "Module `$fileName` (${code.length} chars) is already defined."
        }
    }

    private fun stitchModules(modules: Map<String, String>): String =
        modules.entries.joinToString("\n\n") { (name, code) ->
            "/* === module: $name === */\n${code.trim()}"
        }

    suspend fun checkBackendHealth(baseUrl: String): BackendHealthStatus =
        backendClient.checkBackendHealth(baseUrl)

    suspend fun checkGithubBuildHealth(
        owner: String,
        repo: String,
        token: String
    ): BackendHealthStatus = githubBuildClient.checkHealth(owner, repo, token)

    suspend fun buildGithubCloudApk(
        context: Context,
        owner: String,
        repo: String,
        token: String,
        project: AppProject,
        targetUri: Uri,
        onStage: (ApkBuildStage, String, Float) -> Unit,
        onLog: (String) -> Unit
    ): Result<Long> = githubBuildClient.buildAndDownloadDebugApk(
        context = context,
        owner = owner,
        repo = repo,
        token = token,
        project = project,
        targetUri = targetUri,
        onStage = onStage,
        onLog = onLog
    )

    suspend fun triggerAndroidBackendBuild(
        baseUrl: String,
        authToken: String,
        project: AppProject,
        format: AndroidBuildFormat,
        onStage: (ApkBuildStage, String, Float) -> Unit,
        onLog: (String) -> Unit
    ): Result<String> = backendClient.triggerAndroidBackendBuild(
        baseUrl = baseUrl,
        authToken = authToken,
        project = project,
        format = format,
        onStage = onStage,
        onLog = onLog
    )

    suspend fun downloadArtifactToUri(
        context: Context,
        downloadUrl: String,
        authToken: String,
        verifyApkHeader: Boolean,
        targetUri: Uri,
        onLog: (String) -> Unit
    ): Result<Long> = backendClient.downloadArtifactToUri(
        context = context,
        downloadUrl = downloadUrl,
        authToken = authToken,
        verifyApkHeader = verifyApkHeader,
        targetUri = targetUri,
        onLog = onLog
    )
}

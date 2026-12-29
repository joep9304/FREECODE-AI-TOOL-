package com.example.data

import android.content.Context
import android.net.Uri
import android.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

private val GITHUB_JSON = "application/json; charset=utf-8".toMediaType()
private val OWNER_REGEX = Regex("^[A-Za-z0-9](?:[A-Za-z0-9-]{0,37}[A-Za-z0-9])?$")
private val REPO_REGEX = Regex("^[A-Za-z0-9._-]{1,100}$")
private const val GITHUB_API = "https://api.github.com"
private const val WORKFLOW_FILE_PATH = ".github/workflows/android-apk-build.yml"
private const val WORKFLOW_FILE_NAME = "android-apk-build.yml"
private const val ARTIFACT_NAME = "freecode-debug-apk"
private const val MAX_POLL_ATTEMPTS = 90 // ~6 minutes max @ 4s intervals
private const val POLL_INTERVAL_MS = 4_000L

/**
 * Real cloud Android APK build client backed by GitHub Actions Ubuntu Linux runners.
 *
 * How it works:
 * 1. Validates owner/repo/token strictly over HTTPS pinned to https://api.github.com.
 * 2. Generates a complete Android Studio Gradle project (manifest, build files, resources, Kotlin activity, web assets).
 * 3. Ensures the workflow file exists on the repo, pushes all project files to an isolated temporary branch
 *    (`freecode-build-<id>`), which immediately triggers the Linux CI workflow installing JDK 17,
 *    Android SDK Command Line Tools, Platform Tools, Build Tools 35.0.0, Platform android-35, and Gradle 8.10.2.
 * 4. Polls live GitHub Actions job steps and streams real stage updates to the UI.
 * 5. Downloads the artifact ZIP, extracts ONLY the genuine `.apk` inside it, verifies ZIP/APK magic bytes
 *    plus `AndroidManifest.xml` and `.dex` bytecode inside the APK, and writes it directly to the user's phone via SAF.
 * 6. Always cleans up the temporary build branch and local cache file in `finally`.
 */
class GitHubActionsBuildClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(45, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
) {
    private fun validateCoordinates(owner: String, repo: String, token: String) {
        val cleanOwner = owner.trim()
        val cleanRepo = repo.trim()
        require(OWNER_REGEX.matches(cleanOwner)) { "Invalid GitHub username/organization name." }
        require(REPO_REGEX.matches(cleanRepo) && !cleanRepo.contains("..")) { "Invalid GitHub repository name." }
        require(token.isNotBlank()) { "A GitHub Personal Access Token is required to run cloud builds." }
    }

    private fun githubRequestBuilder(url: String, token: String): Request.Builder =
        Request.Builder()
            .url(url)
            .addHeader("Accept", "application/vnd.github+json")
            .addHeader("X-GitHub-Api-Version", "2022-11-28")
            .addHeader("Authorization", "Bearer ${token.trim()}")

    suspend fun checkHealth(owner: String, repo: String, token: String): BackendHealthStatus =
        withContext(Dispatchers.IO) {
            val cleanOwner = owner.trim()
            val cleanRepo = repo.trim()
            val cleanToken = token.trim()
            if (cleanOwner.isBlank() || cleanRepo.isBlank() || cleanToken.isBlank()) {
                return@withContext BackendHealthStatus(
                    connected = false,
                    androidSdkAvailable = false,
                    activeProviderLabel = CloudBuildProvider.GITHUB_ACTIONS.label,
                    statusMessage = "Enter GitHub owner, repository, and token to enable cloud APK builds"
                )
            }
            try {
                validateCoordinates(cleanOwner, cleanRepo, cleanToken)
            } catch (e: Exception) {
                return@withContext BackendHealthStatus(
                    connected = false,
                    androidSdkAvailable = false,
                    activeProviderLabel = CloudBuildProvider.GITHUB_ACTIONS.label,
                    statusMessage = e.localizedMessage ?: "Invalid GitHub configuration"
                )
            }

            try {
                val repoReq = githubRequestBuilder("$GITHUB_API/repos/$cleanOwner/$cleanRepo", cleanToken)
                    .get()
                    .build()
                httpClient.newCall(repoReq).execute().use { res ->
                    if (res.code == 401) {
                        return@withContext BackendHealthStatus(
                            connected = false,
                            androidSdkAvailable = false,
                            activeProviderLabel = CloudBuildProvider.GITHUB_ACTIONS.label,
                            statusMessage = "GitHub token unauthorized (HTTP 401). Check token scopes."
                        )
                    }
                    if (res.code == 404) {
                        // Verify token can read /user so we know it can auto-create the repo on first build
                        val userReq = githubRequestBuilder("$GITHUB_API/user", cleanToken).get().build()
                        return@withContext httpClient.newCall(userReq).execute().use { userRes ->
                            if (userRes.isSuccessful) {
                                BackendHealthStatus(
                                    connected = true,
                                    androidSdkAvailable = true,
                                    gradleVersion = "8.10.2 (Cloud)",
                                    javaVersion = "17 (ubuntu-latest)",
                                    authRequired = true,
                                    activeProviderLabel = "GitHub Actions CI",
                                    statusMessage = "GitHub connected • Repo '$cleanRepo' will be created automatically"
                                )
                            } else {
                                BackendHealthStatus(
                                    connected = false,
                                    androidSdkAvailable = false,
                                    activeProviderLabel = CloudBuildProvider.GITHUB_ACTIONS.label,
                                    statusMessage = "Repository not found and token cannot create repos (HTTP ${userRes.code})"
                                )
                            }
                        }
                    }
                    if (!res.isSuccessful) {
                        return@withContext BackendHealthStatus(
                            connected = false,
                            androidSdkAvailable = false,
                            activeProviderLabel = CloudBuildProvider.GITHUB_ACTIONS.label,
                            statusMessage = "GitHub returned HTTP ${res.code}"
                        )
                    }
                    val json = JSONObject(res.body?.string().orEmpty())
                    val permissions = json.optJSONObject("permissions")
                    val canPush = permissions?.optBoolean("push", true) ?: true
                    if (!canPush) {
                        return@withContext BackendHealthStatus(
                            connected = false,
                            androidSdkAvailable = false,
                            activeProviderLabel = CloudBuildProvider.GITHUB_ACTIONS.label,
                            statusMessage = "Token lacks write permission on $cleanOwner/$cleanRepo"
                        )
                    }
                    BackendHealthStatus(
                        connected = true,
                        androidSdkAvailable = true,
                        gradleVersion = "8.10.2 (Cloud)",
                        javaVersion = "17 (ubuntu-latest)",
                        authRequired = true,
                        activeProviderLabel = "GitHub Actions CI",
                        statusMessage = "GitHub Actions ready • $cleanOwner/$cleanRepo (ubuntu-latest + Android SDK 35)"
                    )
                }
            } catch (e: Exception) {
                BackendHealthStatus(
                    connected = false,
                    androidSdkAvailable = false,
                    activeProviderLabel = CloudBuildProvider.GITHUB_ACTIONS.label,
                    statusMessage = "GitHub unreachable: ${e.localizedMessage ?: "network error"}"
                )
            }
        }

    suspend fun buildAndDownloadDebugApk(
        context: Context,
        owner: String,
        repo: String,
        token: String,
        project: AppProject,
        targetUri: Uri,
        onStage: (ApkBuildStage, String, Float) -> Unit,
        onLog: (String) -> Unit
    ): Result<Long> = withContext(Dispatchers.IO) {
        val cleanOwner = owner.trim()
        val cleanRepo = repo.trim()
        val cleanToken = token.trim()

        try {
            validateCoordinates(cleanOwner, cleanRepo, cleanToken)
        } catch (e: Exception) {
            return@withContext Result.failure(e)
        }

        val validation = CodeValidator.validateApp(project.indexHtml, project.stylesCss, project.appJs)
        if (!validation.isValid) {
            return@withContext Result.failure(
                IllegalStateException("Cannot build incomplete project. Fix validation errors first: ${validation.summary()}")
            )
        }

        val shortId = UUID.randomUUID().toString().substring(0, 8)
        val tempBranch = "freecode-build-$shortId"
        val tempZipFile = File(context.cacheDir, "gh-artifact-$shortId.zip")
        val tempApkFile = File(context.cacheDir, "gh-verified-$shortId.apk")
        var branchCreated = false

        try {
            onStage(ApkBuildStage.PREPARING, "Generating Android Studio Gradle project...", 0.08f)
            val androidProject = AndroidProjectGenerator.generate(project)
            onLog("[Cloud CI] Generated Android Gradle project ${androidProject.applicationId} (${androidProject.files.size} files)")

            // Step 1: Ensure repo exists and fetch default branch
            val defaultBranch = ensureRepoAndGetDefaultBranch(cleanOwner, cleanRepo, cleanToken, onLog)
            onLog("[Cloud CI] Using repository $cleanOwner/$cleanRepo (default branch: $defaultBranch)")

            // Step 2: Get base commit SHA
            var baseCommitSha = getBranchCommitSha(cleanOwner, cleanRepo, defaultBranch, cleanToken)
            val baseTreeSha = getCommitTreeSha(cleanOwner, cleanRepo, baseCommitSha, cleanToken)

            // Step 3: Commit all generated Android Studio files onto isolated temp branch
            onStage(ApkBuildStage.PREPARING, "Uploading Android project files to cloud runner...", 0.16f)
            onLog("[Cloud CI] Uploading ${androidProject.files.size} project files to temporary branch $tempBranch...")

            val newTreeSha = createTree(cleanOwner, cleanRepo, baseTreeSha, androidProject.files, cleanToken)
            val buildCommitSha = createCommit(
                owner = cleanOwner,
                repo = cleanRepo,
                message = "Freecode AI cloud APK build: ${androidProject.appName} ($shortId)",
                treeSha = newTreeSha,
                parentSha = baseCommitSha,
                token = cleanToken
            )
            createBranchRef(cleanOwner, cleanRepo, tempBranch, buildCommitSha, cleanToken)
            branchCreated = true
            onLog("[Cloud CI] Triggered ubuntu-latest Android SDK workflow on $tempBranch (${buildCommitSha.take(7)})")

            // Step 4: Poll GitHub Actions for the workflow run matching buildCommitSha
            onStage(ApkBuildStage.DEPENDENCIES, "Waiting for cloud Linux runner to start...", 0.24f)
            val runId = awaitWorkflowRunId(cleanOwner, cleanRepo, tempBranch, buildCommitSha, cleanToken, onLog)
            onLog("[Cloud CI] Workflow run #$runId started on GitHub Actions Linux runner")

            // Step 5: Poll live job steps until completion
            val conclusion = pollWorkflowRun(
                owner = cleanOwner,
                repo = cleanRepo,
                runId = runId,
                token = cleanToken,
                onStage = onStage,
                onLog = onLog
            )

            if (conclusion != "success") {
                val errorSummary = extractFailureReason(cleanOwner, cleanRepo, runId, cleanToken)
                throw IllegalStateException(
                    "Cloud Gradle build failed ($conclusion): ${errorSummary.ifBlank { "Check GitHub Actions run #$runId logs for details." }}"
                )
            }

            // Step 6: Locate & download genuine APK artifact ZIP
            onStage(ApkBuildStage.SIGNING, "Downloading & verifying compiled APK...", 0.88f)
            val artifactUrl = findApkArtifactDownloadUrl(cleanOwner, cleanRepo, runId, cleanToken)
                ?: throw IllegalStateException("Build finished but no '$ARTIFACT_NAME' APK artifact was uploaded.")

            downloadArtifactZip(artifactUrl, cleanToken, tempZipFile)
            onLog("[Cloud CI] Downloaded artifact archive (${formatMb(tempZipFile.length())})")

            // Step 7: Extract the genuine .apk inside the GitHub artifact ZIP (never rename the ZIP!)
            extractVerifiedApk(tempZipFile, tempApkFile)
            onLog("[Verify] Confirmed valid APK header, AndroidManifest.xml, and DEX bytecode (${formatMb(tempApkFile.length())})")

            // Step 8: Write the verified .apk binary directly to the user's phone via SAF
            val writtenBytes = copyFileToUri(context, tempApkFile, targetUri)
            if (writtenBytes <= 0L) {
                throw IOException("Saved APK file was empty (0 bytes).")
            }

            Result.success(writtenBytes)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException(e.localizedMessage ?: "Cloud APK build failed.")
            )
        } finally {
            // Always clean up temporary branch and local cache files
            if (branchCreated) {
                runCatching {
                    deleteBranchRef(cleanOwner, cleanRepo, tempBranch, cleanToken)
                    onLog("[Cleanup] Deleted temporary cloud branch $tempBranch")
                }
            }
            runCatching { if (tempZipFile.exists()) tempZipFile.delete() }
            runCatching { if (tempApkFile.exists()) tempApkFile.delete() }
        }
    }

    private fun ensureRepoAndGetDefaultBranch(
        owner: String,
        repo: String,
        token: String,
        onLog: (String) -> Unit
    ): String {
        val getReq = githubRequestBuilder("$GITHUB_API/repos/$owner/$repo", token).get().build()
        httpClient.newCall(getReq).execute().use { res ->
            if (res.isSuccessful) {
                val json = JSONObject(res.body?.string().orEmpty())
                return json.optString("default_branch", "main").ifBlank { "main" }
            }
            if (res.code != 404) {
                throw IllegalStateException("GitHub repo access failed (HTTP ${res.code}). Verify repository name and token.")
            }
        }

        // Auto-create private build repository for the authenticated user
        onLog("[Cloud CI] Repository $owner/$repo not found; creating private build repository...")
        val createBody = JSONObject().apply {
            put("name", repo)
            put("private", true)
            put("auto_init", true)
            put("description", "Freecode AI cloud Android APK build workspace")
        }
        val createReq = githubRequestBuilder("$GITHUB_API/user/repos", token)
            .post(createBody.toString().toRequestBody(GITHUB_JSON))
            .build()
        httpClient.newCall(createReq).execute().use { res ->
            val body = res.body?.string().orEmpty()
            if (!res.isSuccessful) {
                throw IllegalStateException("Could not create GitHub repo '$repo' (HTTP ${res.code}): ${extractGithubMessage(body)}")
            }
            val json = JSONObject(body)
            return json.optString("default_branch", "main").ifBlank { "main" }
        }
    }

    private fun getBranchCommitSha(owner: String, repo: String, branch: String, token: String): String {
        repeat(4) { attempt ->
            val req = githubRequestBuilder("$GITHUB_API/repos/$owner/$repo/git/ref/heads/$branch", token)
                .get()
                .build()
            httpClient.newCall(req).execute().use { res ->
                if (res.isSuccessful) {
                    return JSONObject(res.body?.string().orEmpty())
                        .getJSONObject("object")
                        .getString("sha")
                }
                if (res.code == 404 && attempt < 3) {
                    Thread.sleep(1500L)
                } else {
                    throw IllegalStateException("Could not read branch '$branch' (HTTP ${res.code}).")
                }
            }
        }
        throw IllegalStateException("Branch '$branch' was not ready yet.")
    }

    private fun getCommitTreeSha(owner: String, repo: String, commitSha: String, token: String): String {
        val req = githubRequestBuilder("$GITHUB_API/repos/$owner/$repo/git/commits/$commitSha", token)
            .get()
            .build()
        httpClient.newCall(req).execute().use { res ->
            val body = res.body?.string().orEmpty()
            if (!res.isSuccessful) {
                throw IllegalStateException("Could not read base commit (HTTP ${res.code}): ${extractGithubMessage(body)}")
            }
            return JSONObject(body).getJSONObject("tree").getString("sha")
        }
    }

    private fun createTree(
        owner: String,
        repo: String,
        baseTreeSha: String,
        files: Map<String, String>,
        token: String
    ): String {
        val treeArray = JSONArray()
        files.forEach { (path, content) ->
            // Use blob creation for reliable UTF-8 & workflow YAML handling
            val blobSha = createBlob(owner, repo, content, token)
            treeArray.put(
                JSONObject().apply {
                    put("path", path)
                    put("mode", "100644")
                    put("type", "blob")
                    put("sha", blobSha)
                }
            )
        }
        val payload = JSONObject().apply {
            put("base_tree", baseTreeSha)
            put("tree", treeArray)
        }
        val req = githubRequestBuilder("$GITHUB_API/repos/$owner/$repo/git/trees", token)
            .post(payload.toString().toRequestBody(GITHUB_JSON))
            .build()
        httpClient.newCall(req).execute().use { res ->
            val body = res.body?.string().orEmpty()
            if (!res.isSuccessful) {
                throw IllegalStateException("Failed uploading project tree (HTTP ${res.code}): ${extractGithubMessage(body)}")
            }
            return JSONObject(body).getString("sha")
        }
    }

    private fun createBlob(owner: String, repo: String, content: String, token: String): String {
        val encoded = Base64.encodeToString(content.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        val payload = JSONObject().apply {
            put("content", encoded)
            put("encoding", "base64")
        }
        val req = githubRequestBuilder("$GITHUB_API/repos/$owner/$repo/git/blobs", token)
            .post(payload.toString().toRequestBody(GITHUB_JSON))
            .build()
        httpClient.newCall(req).execute().use { res ->
            val body = res.body?.string().orEmpty()
            if (!res.isSuccessful) {
                throw IllegalStateException("Failed uploading file blob (HTTP ${res.code}): ${extractGithubMessage(body)}")
            }
            return JSONObject(body).getString("sha")
        }
    }

    private fun createCommit(
        owner: String,
        repo: String,
        message: String,
        treeSha: String,
        parentSha: String,
        token: String
    ): String {
        val payload = JSONObject().apply {
            put("message", message)
            put("tree", treeSha)
            put("parents", JSONArray().put(parentSha))
        }
        val req = githubRequestBuilder("$GITHUB_API/repos/$owner/$repo/git/commits", token)
            .post(payload.toString().toRequestBody(GITHUB_JSON))
            .build()
        httpClient.newCall(req).execute().use { res ->
            val body = res.body?.string().orEmpty()
            if (!res.isSuccessful) {
                throw IllegalStateException("Failed creating build commit (HTTP ${res.code}): ${extractGithubMessage(body)}")
            }
            return JSONObject(body).getString("sha")
        }
    }

    private fun createBranchRef(owner: String, repo: String, branch: String, commitSha: String, token: String) {
        val payload = JSONObject().apply {
            put("ref", "refs/heads/$branch")
            put("sha", commitSha)
        }
        val req = githubRequestBuilder("$GITHUB_API/repos/$owner/$repo/git/refs", token)
            .post(payload.toString().toRequestBody(GITHUB_JSON))
            .build()
        httpClient.newCall(req).execute().use { res ->
            val body = res.body?.string().orEmpty()
            if (!res.isSuccessful) {
                throw IllegalStateException("Failed creating build branch (HTTP ${res.code}): ${extractGithubMessage(body)}")
            }
        }
    }

    private fun deleteBranchRef(owner: String, repo: String, branch: String, token: String) {
        val req = githubRequestBuilder("$GITHUB_API/repos/$owner/$repo/git/refs/heads/$branch", token)
            .delete()
            .build()
        httpClient.newCall(req).execute().close()
    }

    private suspend fun awaitWorkflowRunId(
        owner: String,
        repo: String,
        branch: String,
        commitSha: String,
        token: String,
        onLog: (String) -> Unit
    ): Long {
        repeat(15) { attempt ->
            val url = "$GITHUB_API/repos/$owner/$repo/actions/workflows/$WORKFLOW_FILE_NAME/runs?branch=$branch&per_page=5"
            val req = githubRequestBuilder(url, token).get().build()
            httpClient.newCall(req).execute().use { res ->
                if (res.isSuccessful) {
                    val runs = JSONObject(res.body?.string().orEmpty()).optJSONArray("workflow_runs")
                    if (runs != null) {
                        for (i in 0 until runs.length()) {
                            val run = runs.optJSONObject(i) ?: continue
                            if (run.optString("head_sha") == commitSha) {
                                return run.getLong("id")
                            }
                        }
                    }
                }
            }
            if (attempt == 3) {
                onLog("[Cloud CI] Waiting for GitHub Actions to queue $WORKFLOW_FILE_PATH...")
            }
            delay(3_000L)
        }
        throw IllegalStateException("GitHub Actions did not start a build run within 45s. Make sure Actions are enabled in your repository settings and token has 'workflow' permission.")
    }

    private suspend fun pollWorkflowRun(
        owner: String,
        repo: String,
        runId: Long,
        token: String,
        onStage: (ApkBuildStage, String, Float) -> Unit,
        onLog: (String) -> Unit
    ): String {
        var lastLoggedStep = ""
        repeat(MAX_POLL_ATTEMPTS) {
            val runReq = githubRequestBuilder("$GITHUB_API/repos/$owner/$repo/actions/runs/$runId", token)
                .get()
                .build()
            val runJson = httpClient.newCall(runReq).execute().use { res ->
                if (!res.isSuccessful) {
                    throw IllegalStateException("Failed polling workflow run #$runId (HTTP ${res.code}).")
                }
                JSONObject(res.body?.string().orEmpty())
            }

            // Inspect job steps for accurate 5-stage progress
            val jobsReq = githubRequestBuilder("$GITHUB_API/repos/$owner/$repo/actions/runs/$runId/jobs", token)
                .get()
                .build()
            httpClient.newCall(jobsReq).execute().use { res ->
                if (res.isSuccessful) {
                    val jobs = JSONObject(res.body?.string().orEmpty()).optJSONArray("jobs")
                    val job = jobs?.optJSONObject(0)
                    val steps = job?.optJSONArray("steps")
                    if (steps != null) {
                        for (i in 0 until steps.length()) {
                            val step = steps.optJSONObject(i) ?: continue
                            val stepStatus = step.optString("status")
                            val stepName = step.optString("name")
                            if (stepStatus == "in_progress" && stepName.isNotBlank()) {
                                val (stage, pct) = mapWorkflowStepToStage(stepName)
                                onStage(stage, stepName, pct)
                                if (stepName != lastLoggedStep) {
                                    lastLoggedStep = stepName
                                    onLog("[Runner] $stepName...")
                                }
                                break
                            }
                        }
                    }
                }
            }

            val status = runJson.optString("status")
            if (status == "completed") {
                return runJson.optString("conclusion", "failure")
            }
            delay(POLL_INTERVAL_MS)
        }
        throw IllegalStateException("Cloud APK build timed out after 6 minutes. You can retry the build.")
    }

    private fun mapWorkflowStepToStage(stepName: String): Pair<ApkBuildStage, Float> {
        val lower = stepName.lowercase()
        return when {
            "checkout" in lower || "detect" in lower || "prepare" in lower ->
                ApkBuildStage.PREPARING to 0.16f
            "java" in lower || "jdk" in lower || "sdk" in lower || "gradle" in lower && "build" !in lower ->
                ApkBuildStage.DEPENDENCIES to 0.36f
            "compile" in lower || "assemble" in lower || "build debug apk" in lower ->
                ApkBuildStage.COMPILING to 0.64f
            "verify" in lower || "sign" in lower || "upload" in lower || "locate" in lower ->
                ApkBuildStage.SIGNING to 0.84f
            else -> ApkBuildStage.COMPILING to 0.50f
        }
    }

    private fun extractFailureReason(owner: String, repo: String, runId: Long, token: String): String {
        return try {
            val jobsReq = githubRequestBuilder("$GITHUB_API/repos/$owner/$repo/actions/runs/$runId/jobs", token)
                .get()
                .build()
            val jobsJson = httpClient.newCall(jobsReq).execute().use { res ->
                if (!res.isSuccessful) return ""
                JSONObject(res.body?.string().orEmpty())
            }
            val job = jobsJson.optJSONArray("jobs")?.optJSONObject(0) ?: return ""
            val jobId = job.optLong("id", -1L)
            val failedStepName = buildString {
                val steps = job.optJSONArray("steps")
                if (steps != null) {
                    for (i in 0 until steps.length()) {
                        val s = steps.optJSONObject(i) ?: continue
                        if (s.optString("conclusion") == "failure") {
                            append(s.optString("name"))
                            break
                        }
                    }
                }
            }
            if (jobId <= 0L) return failedStepName
            val logReq = githubRequestBuilder("$GITHUB_API/repos/$owner/$repo/actions/jobs/$jobId/logs", token)
                .get()
                .build()
            val snippet = httpClient.newCall(logReq).execute().use { res ->
                if (!res.isSuccessful) return failedStepName
                res.body?.string().orEmpty()
                    .lines()
                    .filter { line ->
                        line.contains("error:", ignoreCase = true) ||
                            line.contains("FAILURE:", ignoreCase = true) ||
                            line.contains("What went wrong:", ignoreCase = true) ||
                            line.contains("Could not ", ignoreCase = true)
                    }
                    .takeLast(4)
                    .joinToString(" | ")
                    .take(360)
            }
            if (snippet.isNotBlank()) "$failedStepName — $snippet" else failedStepName
        } catch (_: Exception) {
            ""
        }
    }

    private fun findApkArtifactDownloadUrl(owner: String, repo: String, runId: Long, token: String): String? {
        val req = githubRequestBuilder("$GITHUB_API/repos/$owner/$repo/actions/runs/$runId/artifacts", token)
            .get()
            .build()
        httpClient.newCall(req).execute().use { res ->
            if (!res.isSuccessful) return null
            val artifacts = JSONObject(res.body?.string().orEmpty()).optJSONArray("artifacts") ?: return null
            for (i in 0 until artifacts.length()) {
                val art = artifacts.optJSONObject(i) ?: continue
                if (!art.optBoolean("expired", false)) {
                    val name = art.optString("name")
                    if (name == ARTIFACT_NAME || name.contains("apk", ignoreCase = true)) {
                        return art.optString("archive_download_url").takeIf { it.isNotBlank() }
                    }
                }
            }
        }
        return null
    }

    private fun downloadArtifactZip(downloadUrl: String, token: String, destFile: File) {
        val req = githubRequestBuilder(downloadUrl, token).get().build()
        httpClient.newCall(req).execute().use { res ->
            if (!res.isSuccessful) {
                throw IllegalStateException("Failed downloading artifact from GitHub Actions (HTTP ${res.code}).")
            }
            val body = res.body ?: throw IllegalStateException("Artifact download returned empty body.")
            FileOutputStream(destFile).use { out ->
                body.byteStream().use { input ->
                    input.copyTo(out)
                }
                out.flush()
            }
        }
    }

    /**
     * Unzips GitHub's artifact wrapper ZIP to extract the genuine `.apk` binary
     * and rigorously verifies that the extracted file is a real Android APK package
     * containing `AndroidManifest.xml` and at least one `.dex` bytecode file.
     */
    private fun extractVerifiedApk(artifactZip: File, destApk: File) {
        var foundApk = false
        ZipInputStream(FileInputStream(artifactZip)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                val name = entry.name
                if (!entry.isDirectory && name.endsWith(".apk", ignoreCase = true) && !name.contains("..")) {
                    FileOutputStream(destApk).use { out ->
                        zis.copyTo(out)
                        out.flush()
                    }
                    foundApk = true
                    zis.closeEntry()
                    break
                }
                zis.closeEntry()
            }
        }
        if (!foundApk || !destApk.exists() || destApk.length() < 1024L) {
            throw IllegalStateException("GitHub Actions artifact did not contain a valid compiled .apk binary.")
        }

        // Verify APK ZIP magic header (PK\x03\x04)
        val header = ByteArray(4)
        FileInputStream(destApk).use { it.read(header) }
        val isZipHeader = header[0] == 0x50.toByte() &&
            header[1] == 0x4B.toByte() &&
            header[2] == 0x03.toByte() &&
            header[3] == 0x04.toByte()
        if (!isZipHeader) {
            throw IllegalStateException("Extracted file is not a valid Android APK package header.")
        }

        // Verify genuine Android APK contents: AndroidManifest.xml + compiled .dex bytecode
        ZipFile(destApk).use { apkZip ->
            val entries = apkZip.entries().toList().map { it.name }
            if (!entries.contains("AndroidManifest.xml") || entries.none { it.endsWith(".dex") }) {
                throw IllegalStateException("Downloaded package is missing AndroidManifest.xml or compiled DEX bytecode.")
            }
        }
    }

    private fun copyFileToUri(context: Context, sourceFile: File, targetUri: Uri): Long {
        var total = 0L
        val outStream = context.contentResolver.openOutputStream(targetUri)
            ?: throw IOException("Could not open destination file on phone for saving APK.")
        outStream.use { out ->
            FileInputStream(sourceFile).use { input ->
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    total += read
                }
            }
            out.flush()
        }
        return total
    }

    private fun extractGithubMessage(body: String): String = try {
        JSONObject(body).optString("message").ifBlank { body.take(180) }
    } catch (_: Exception) {
        body.take(180)
    }

    private fun formatMb(bytes: Long): String =
        String.format(java.util.Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
}

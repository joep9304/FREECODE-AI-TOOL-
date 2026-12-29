package com.example.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

enum class ExportPackageMode(val suffix: String, val label: String) {
    ANDROID_STUDIO("android-studio", "Android Studio Gradle Project (.ZIP)"),
    WEBSITE("website", "Complete Website (.ZIP)"),
    FULL("full", "Full Source + Mobile Build Pack (.ZIP)"),
    IOS("ios", "iPhone (iOS) Source & CI Pack (.ZIP)")
}

object ZipExportEngine {
    fun suggestedFileName(project: AppProject, mode: ExportPackageMode): String =
        "${ProjectScaffold.slugify(project.name)}-${mode.suffix}.zip"

    suspend fun writeProjectZip(
        context: Context,
        targetUri: Uri,
        project: AppProject,
        mode: ExportPackageMode,
        onLog: (String) -> Unit
    ): Result<Long> = withContext(Dispatchers.IO) {
        try {
            val entries = linkedMapOf<String, String>()
            when (mode) {
                ExportPackageMode.ANDROID_STUDIO -> {
                    val androidProject = AndroidProjectGenerator.generate(project)
                    onLog("[Android] Generated Gradle project (${androidProject.applicationId})")
                    entries.putAll(androidProject.files)
                }

                ExportPackageMode.WEBSITE -> {
                    entries["index.html"] = project.indexHtml
                    entries["styles.css"] = project.stylesCss
                    entries["app.js"] = project.appJs
                }

                ExportPackageMode.IOS -> {
                    entries["www/index.html"] = project.indexHtml
                    entries["www/styles.css"] = project.stylesCss
                    entries["www/app.js"] = project.appJs
                    entries["package.json"] = project.packageJson
                    entries["capacitor.config.json"] = project.capacitorConfig
                    entries[".github/workflows/ios-build.yml"] = project.iosWorkflow
                    entries["README-IOS.md"] = ProjectScaffold.buildIosReadme(project.name)
                }

                ExportPackageMode.FULL -> {
                    entries["index.html"] = project.indexHtml
                    entries["styles.css"] = project.stylesCss
                    entries["app.js"] = project.appJs
                    entries["www/index.html"] = project.indexHtml
                    entries["www/styles.css"] = project.stylesCss
                    entries["www/app.js"] = project.appJs
                    entries["package.json"] = project.packageJson
                    entries["capacitor.config.json"] = project.capacitorConfig
                    entries[".github/workflows/android-build.yml"] = project.androidWorkflow
                    entries[".github/workflows/ios-build.yml"] = project.iosWorkflow
                    val androidProject = AndroidProjectGenerator.generate(project)
                    androidProject.files.forEach { (relPath, content) ->
                        entries["android-studio/$relPath"] = content
                    }
                }
            }

            var totalBytes = 0L
            val resolver = context.applicationContext.contentResolver
            val outStream = resolver.openOutputStream(targetUri)
                ?: throw IllegalStateException("Could not open destination file for writing.")

            outStream.use { raw ->
                ZipOutputStream(BufferedOutputStream(raw)).use { zos ->
                    entries.forEach { (path, content) ->
                        val bytes = content.toByteArray(Charsets.UTF_8)
                        zos.putNextEntry(ZipEntry(path))
                        zos.write(bytes)
                        zos.closeEntry()
                        totalBytes += bytes.size
                        onLog("+ Added $path (${bytes.size} bytes)")
                    }
                    zos.finish()
                }
            }
            Result.success(totalBytes)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

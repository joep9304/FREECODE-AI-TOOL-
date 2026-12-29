package com.example.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidProjectGeneratorTest {

    @Test
    fun generate_producesCompleteAndroidStudioGradleProject() {
        val project = AppProject(
            id = "p1",
            name = "Habit Tracker",
            summary = "Daily habit streaks",
            platform = TargetPlatform.ANDROID.id,
            indexHtml = "<!DOCTYPE html><html><body><h1>Hi</h1></body></html>",
            stylesCss = "body { color: white; }",
            appJs = "console.log('ready');"
        )

        val android = AndroidProjectGenerator.generate(project)
        assertEquals("io.freecode.habittracker", android.applicationId)

        val requiredPaths = listOf(
            "settings.gradle.kts",
            "build.gradle.kts",
            "gradle.properties",
            "app/build.gradle.kts",
            "app/proguard-rules.pro",
            "app/src/main/AndroidManifest.xml",
            "app/src/main/java/io/freecode/habittracker/MainActivity.kt",
            "app/src/main/res/values/strings.xml",
            "app/src/main/res/values/colors.xml",
            "app/src/main/res/values/themes.xml",
            "app/src/main/res/drawable/ic_launcher_background.xml",
            "app/src/main/res/drawable/ic_launcher_foreground.xml",
            "app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml",
            "app/src/main/res/mipmap-anydpi-v26/ic_launcher_round.xml",
            "app/src/main/assets/www/index.html",
            "app/src/main/assets/www/styles.css",
            "app/src/main/assets/www/app.js",
            ".github/workflows/android-apk-build.yml",
            "README-ANDROID.md"
        )
        requiredPaths.forEach { path ->
            assertTrue("Missing generated file: $path", android.files.containsKey(path))
            assertTrue("Empty generated file: $path", android.files[path].orEmpty().isNotBlank())
        }

        val manifest = android.files["app/src/main/AndroidManifest.xml"].orEmpty()
        assertFalse(manifest.contains("REQUEST_INSTALL_PACKAGES"))
        assertTrue(manifest.contains("android.permission.INTERNET"))
        assertTrue(manifest.contains("android:usesCleartextTraffic=\"false\""))
    }

    @Test
    fun generate_escapesSpecialCharactersAndReservedKeywords() {
        val project = AppProject(
            name = "123 <A&B>'s \"App\"",
            indexHtml = "<!DOCTYPE html><html><body></body></html>",
            stylesCss = "body {}",
            appJs = "console.log(1);"
        )
        val android = AndroidProjectGenerator.generate(project)
        assertTrue(android.packageName.startsWith("io.freecode.app"))

        val stringsXml = android.files["app/src/main/res/values/strings.xml"].orEmpty()
        assertTrue(stringsXml.contains("&lt;A&amp;B&gt;"))
        assertFalse(stringsXml.contains("<A&B>"))

        assertEquals("classapp", AndroidProjectGenerator.sanitizePackageSegment("class"))
    }

    @Test
    fun apkBuildStage_mapsServerStages() {
        assertEquals(ApkBuildStage.PREPARING, ApkBuildStage.fromServerStage("preparing"))
        assertEquals(ApkBuildStage.DEPENDENCIES, ApkBuildStage.fromServerStage("dependencies"))
        assertEquals(ApkBuildStage.COMPILING, ApkBuildStage.fromServerStage("compiling"))
        assertEquals(ApkBuildStage.SIGNING, ApkBuildStage.fromServerStage("signing"))
        assertEquals(ApkBuildStage.COMPLETED, ApkBuildStage.fromServerStage("completed"))
    }

    @Test
    fun cloudWorkflowYaml_configuresFullLinuxAndroidSdkAndApkVerification() {
        val yaml = AndroidProjectGenerator.buildCloudApkWorkflowYaml("habit-tracker")
        assertTrue(yaml.contains("'freecode-build-*'"))
        assertTrue(yaml.contains("actions/setup-java@v4"))
        assertTrue(yaml.contains("android-actions/setup-android@v3"))
        assertTrue(yaml.contains("platforms;android-35"))
        assertTrue(yaml.contains("build-tools;35.0.0"))
        assertTrue(yaml.contains("gradle/actions/setup-gradle@v4"))
        assertTrue(yaml.contains("assembleDebug"))
        assertTrue(yaml.contains("504b0304"))
        assertTrue(yaml.contains("AndroidManifest.xml"))
        assertTrue(yaml.contains("freecode-debug-apk"))
    }
}

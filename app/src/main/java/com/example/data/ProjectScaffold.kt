package com.example.data

import org.json.JSONObject

data class MobileScaffold(
    val packageJson: String,
    val capacitorConfig: String,
    val androidWorkflow: String,
    val iosWorkflow: String
)

object ProjectScaffold {
    fun slugify(appName: String): String {
        val cleaned = appName.lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
        return cleaned.ifBlank { "freecode-app" }
    }

    fun buildScaffold(appName: String): MobileScaffold {
        val slug = slugify(appName)
        val appIdSlug = slug.replace("-", "").ifBlank { "app" }
        val appId = "io.freecode.$appIdSlug"

        val packageJson = JSONObject().apply {
            put("name", slug)
            put("version", "1.0.0")
            put("description", "Generated with Freecode AI")
            put("scripts", JSONObject().apply {
                put("cap:sync", "npx cap sync")
                put("android:apk", "npx cap sync android && cd android && ./gradlew assembleDebug")
                put("android:aab", "npx cap sync android && cd android && ./gradlew bundleRelease")
            })
            put("dependencies", JSONObject().apply {
                put("@capacitor/core", "^6.1.0")
            })
            put("devDependencies", JSONObject().apply {
                put("@capacitor/cli", "^6.1.0")
                put("@capacitor/android", "^6.1.0")
                put("@capacitor/ios", "^6.1.0")
            })
        }.toString(2)

        val capacitorConfig = JSONObject().apply {
            put("appId", appId)
            put("appName", appName)
            put("webDir", "www")
            put("bundledWebRuntime", false)
        }.toString(2)

        val androidWorkflow = """
            name: Build Android APK & AAB (Free)
            on: [workflow_dispatch, push]
            jobs:
              android:
                runs-on: ubuntu-latest
                steps:
                  - uses: actions/checkout@v4
                  - uses: actions/setup-node@v4
                    with: { node-version: 20 }
                  - uses: actions/setup-java@v4
                    with: { distribution: temurin, java-version: 17 }
                  - run: |
                      mkdir -p www && cp index.html styles.css app.js www/
                      npm install
                      npx cap add android || true
                      npx cap sync android
                      cd android && chmod +x gradlew && ./gradlew assembleDebug bundleRelease
                  - uses: actions/upload-artifact@v4
                    with:
                      name: android-builds
                      path: |
                        android/app/build/outputs/apk/debug/*.apk
                        android/app/build/outputs/bundle/release/*.aab
        """.trimIndent()

        val iosWorkflow = """
            name: Build iOS Xcode Archive (Free on macOS Runner)
            on: [workflow_dispatch]
            jobs:
              ios:
                runs-on: macos-latest
                steps:
                  - uses: actions/checkout@v4
                  - uses: actions/setup-node@v4
                    with: { node-version: 20 }
                  - run: |
                      mkdir -p www && cp index.html styles.css app.js www/
                      npm install
                      npx cap add ios || true
                      npx cap sync ios
                      xcodebuild -workspace ios/App/App.xcworkspace -scheme App -configuration Release -sdk iphoneos CODE_SIGNING_ALLOWED=NO build
                  - uses: actions/upload-artifact@v4
                    with:
                      name: ios-xcode-build
                      path: ios/App/build/
        """.trimIndent()

        return MobileScaffold(
            packageJson = packageJson,
            capacitorConfig = capacitorConfig,
            androidWorkflow = androidWorkflow,
            iosWorkflow = iosWorkflow
        )
    }

    fun buildIosReadme(appName: String): String = """
        # $appName — iPhone (iOS) Build Guide

        1. Run `npm install`
        2. On macOS with Xcode: run `npx cap add ios && npx cap sync ios && npx cap open ios`
        3. Or push this project to GitHub and trigger `.github/workflows/ios-build.yml` on GitHub's free `macos-latest` runner.
    """.trimIndent()

    fun buildCombinedPreviewHtml(project: AppProject): String {
        var combined = project.indexHtml
        if (project.stylesCss.isNotBlank()) {
            val styleTag = "<style>\n${project.stylesCss}\n</style>"
            val headEnd = combined.indexOf("</head>", ignoreCase = true)
            combined = if (headEnd >= 0) {
                combined.substring(0, headEnd) + styleTag + "\n" + combined.substring(headEnd)
            } else {
                "$styleTag\n$combined"
            }
        }
        if (project.appJs.isNotBlank()) {
            val safeJs = project.appJs.replace("</script>", "<\\/script>", ignoreCase = true)
            val scriptTag = "<script>\n$safeJs\n</script>"
            val bodyEnd = combined.indexOf("</body>", ignoreCase = true)
            combined = if (bodyEnd >= 0) {
                combined.substring(0, bodyEnd) + scriptTag + "\n" + combined.substring(bodyEnd)
            } else {
                "$combined\n$scriptTag"
            }
        }
        return combined
    }
}

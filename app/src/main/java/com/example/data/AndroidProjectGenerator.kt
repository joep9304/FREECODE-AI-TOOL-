package com.example.data

/**
 * Generates a complete, genuine, Android Studio-compatible Gradle Android project
 * wrapping the user's generated web application in a native Kotlin WebView Activity.
 *
 * Output files include:
 * - settings.gradle.kts, build.gradle.kts, gradle.properties
 * - app/build.gradle.kts, app/proguard-rules.pro
 * - app/src/main/AndroidManifest.xml (auto-configured, least-privilege)
 * - app/src/main/java/<package>/MainActivity.kt
 * - app/src/main/res/values/{strings,colors,themes}.xml
 * - app/src/main/res/drawable/ic_launcher_{background,foreground}.xml
 * - app/src/main/res/mipmap-anydpi-v26/ic_launcher{,_round}.xml
 * - app/src/main/assets/www/{index.html,styles.css,app.js}
 * - README-ANDROID.md
 */
data class AndroidStudioProject(
    val applicationId: String,
    val packageName: String,
    val appName: String,
    val files: Map<String, String>
)

object AndroidProjectGenerator {

    private val KOTLIN_KEYWORDS = setOf(
        "as", "break", "class", "continue", "do", "else", "false", "for", "fun",
        "if", "in", "interface", "is", "null", "object", "package", "return",
        "super", "this", "throw", "true", "try", "typealias", "typeof", "val",
        "var", "when", "while"
    )

    fun sanitizePackageSegment(raw: String): String {
        var cleaned = raw.lowercase()
            .replace(Regex("[^a-z0-9]"), "")
        if (cleaned.isEmpty() || !cleaned[0].isLetter()) {
            cleaned = "app$cleaned"
        }
        if (cleaned in KOTLIN_KEYWORDS) {
            cleaned = "${cleaned}app"
        }
        return cleaned.take(28)
    }

    fun xmlEscape(raw: String): String = raw
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "\\'")

    fun generate(project: AppProject): AndroidStudioProject {
        val safeAppName = project.name.trim().ifBlank { "Freecode App" }.take(30)
        val xmlAppName = xmlEscape(safeAppName)
        val slug = ProjectScaffold.slugify(safeAppName)
        val pkgSegment = sanitizePackageSegment(slug.replace("-", ""))
        val packageName = "io.freecode.$pkgSegment"
        val packagePath = packageName.replace('.', '/')

        val files = linkedMapOf<String, String>()

        // 1. Root Gradle configuration
        files["settings.gradle.kts"] = """
            pluginManagement {
                repositories {
                    google()
                    mavenCentral()
                    gradlePluginPortal()
                }
            }
            dependencyResolutionManagement {
                repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
                repositories {
                    google()
                    mavenCentral()
                }
            }
            rootProject.name = "${escapeKotlinString(safeAppName)}"
            include(":app")
        """.trimIndent() + "\n"

        files["build.gradle.kts"] = """
            plugins {
                id("com.android.application") version "8.7.2" apply false
                id("org.jetbrains.kotlin.android") version "2.0.21" apply false
            }
        """.trimIndent() + "\n"

        files["gradle.properties"] = """
            org.gradle.jvmargs=-Xmx2048m -Dfile.encoding=UTF-8
            android.useAndroidX=true
            kotlin.code.style=official
            android.nonTransitiveRClass=true
        """.trimIndent() + "\n"

        // 2. App module Gradle build file (debug APK + release AAB ready)
        files["app/build.gradle.kts"] = """
            plugins {
                id("com.android.application")
                id("org.jetbrains.kotlin.android")
            }

            android {
                namespace = "$packageName"
                compileSdk = 35

                defaultConfig {
                    applicationId = "$packageName"
                    minSdk = 24
                    targetSdk = 35
                    versionCode = 1
                    versionName = "1.0.0"
                }

                buildTypes {
                    debug {
                        isMinifyEnabled = false
                        applicationIdSuffix = ""
                    }
                    release {
                        isMinifyEnabled = false
                        proguardFiles(
                            getDefaultProguardFile("proguard-android-optimize.txt"),
                            "proguard-rules.pro"
                        )
                    }
                }

                compileOptions {
                    sourceCompatibility = JavaVersion.VERSION_17
                    targetCompatibility = JavaVersion.VERSION_17
                }
                kotlinOptions {
                    jvmTarget = "17"
                }
                buildFeatures {
                    buildConfig = true
                }
            }

            dependencies {
                implementation("androidx.core:core-ktx:1.15.0")
                implementation("androidx.appcompat:appcompat:1.7.0")
                implementation("androidx.activity:activity-ktx:1.9.3")
                implementation("androidx.webkit:webkit:1.12.1")
                implementation("com.google.android.material:material:1.12.0")
            }
        """.trimIndent() + "\n"

        files["app/proguard-rules.pro"] = """
            # Keep WebView JavaScript interfaces if added later
            -keepattributes *Annotation*
        """.trimIndent() + "\n"

        // 3. Automatically configured AndroidManifest.xml (least-privilege)
        files["app/src/main/AndroidManifest.xml"] = """
            <?xml version="1.0" encoding="utf-8"?>
            <manifest xmlns:android="http://schemas.android.com/apk/res/android">

                <uses-permission android:name="android.permission.INTERNET" />

                <application
                    android:allowBackup="true"
                    android:icon="@mipmap/ic_launcher"
                    android:roundIcon="@mipmap/ic_launcher_round"
                    android:label="@string/app_name"
                    android:supportsRtl="true"
                    android:usesCleartextTraffic="false"
                    android:theme="@style/Theme.GeneratedApp">
                    <activity
                        android:name=".MainActivity"
                        android:exported="true"
                        android:configChanges="orientation|screenSize|keyboardHidden"
                        android:windowSoftInputMode="adjustResize">
                        <intent-filter>
                            <action android:name="android.intent.action.MAIN" />
                            <category android:name="android.intent.category.LAUNCHER" />
                        </intent-filter>
                    </activity>
                </application>

            </manifest>
        """.trimIndent() + "\n"

        // 4. Native Kotlin Activity hosting the generated app inside a hardened WebView
        files["app/src/main/java/$packagePath/MainActivity.kt"] = """
            package $packageName

            import android.annotation.SuppressLint
            import android.graphics.Color
            import android.os.Bundle
            import android.webkit.WebChromeClient
            import android.webkit.WebResourceRequest
            import android.webkit.WebSettings
            import android.webkit.WebView
            import android.webkit.WebViewClient
            import androidx.activity.OnBackPressedCallback
            import androidx.activity.enableEdgeToEdge
            import androidx.appcompat.app.AppCompatActivity
            import androidx.core.view.ViewCompat
            import androidx.core.view.WindowInsetsCompat
            import androidx.webkit.WebViewAssetLoader

            class MainActivity : AppCompatActivity() {

                private lateinit var webView: WebView

                @SuppressLint("SetJavaScriptEnabled")
                override fun onCreate(savedInstanceState: Bundle?) {
                    super.onCreate(savedInstanceState)
                    enableEdgeToEdge()

                    webView = WebView(this).apply {
                        setBackgroundColor(Color.parseColor("#080C17"))
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        webChromeClient = WebChromeClient()

                        val assetLoader = WebViewAssetLoader.Builder()
                            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this@MainActivity))
                            .build()

                        webViewClient = object : WebViewClient() {
                            override fun shouldInterceptRequest(
                                view: WebView,
                                request: WebResourceRequest
                            ) = assetLoader.shouldInterceptRequest(request.url)

                            override fun shouldOverrideUrlLoading(
                                view: WebView,
                                request: WebResourceRequest
                            ): Boolean {
                                val scheme = request.url.scheme?.lowercase().orEmpty()
                                val host = request.url.host?.lowercase().orEmpty()
                                if (scheme == "https" && host == "appassets.androidplatform.net") {
                                    return false
                                }
                                return true
                            }
                        }
                    }

                    ViewCompat.setOnApplyWindowInsetsListener(webView) { view, insets ->
                        val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
                        view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                        insets
                    }

                    setContentView(webView)
                    webView.loadUrl("https://appassets.androidplatform.net/assets/www/index.html")

                    onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
                        override fun handleOnBackPressed() {
                            if (webView.canGoBack()) {
                                webView.goBack()
                            } else {
                                isEnabled = false
                                onBackPressedDispatcher.onBackPressed()
                            }
                        }
                    })
                }

                override fun onDestroy() {
                    webView.destroy()
                    super.onDestroy()
                }
            }
        """.trimIndent() + "\n"

        // 5. Required Android resources (strings, colors, theme, adaptive launcher icon)
        files["app/src/main/res/values/strings.xml"] = """
            <?xml version="1.0" encoding="utf-8"?>
            <resources>
                <string name="app_name">$xmlAppName</string>
            </resources>
        """.trimIndent() + "\n"

        files["app/src/main/res/values/colors.xml"] = """
            <?xml version="1.0" encoding="utf-8"?>
            <resources>
                <color name="ic_launcher_background">#080C17</color>
                <color name="brand_primary">#7C3AED</color>
                <color name="brand_accent">#38BDF8</color>
            </resources>
        """.trimIndent() + "\n"

        files["app/src/main/res/values/themes.xml"] = """
            <?xml version="1.0" encoding="utf-8"?>
            <resources>
                <style name="Theme.GeneratedApp" parent="Theme.Material3.Dark.NoActionBar">
                    <item name="android:windowBackground">@color/ic_launcher_background</item>
                    <item name="colorPrimary">@color/brand_primary</item>
                    <item name="colorSecondary">@color/brand_accent</item>
                </style>
            </resources>
        """.trimIndent() + "\n"

        files["app/src/main/res/drawable/ic_launcher_background.xml"] = """
            <?xml version="1.0" encoding="utf-8"?>
            <vector xmlns:android="http://schemas.android.com/apk/res/android"
                android:width="108dp"
                android:height="108dp"
                android:viewportWidth="108"
                android:viewportHeight="108">
                <path
                    android:fillColor="#080C17"
                    android:pathData="M0,0h108v108h-108z" />
            </vector>
        """.trimIndent() + "\n"

        files["app/src/main/res/drawable/ic_launcher_foreground.xml"] = """
            <?xml version="1.0" encoding="utf-8"?>
            <vector xmlns:android="http://schemas.android.com/apk/res/android"
                android:width="108dp"
                android:height="108dp"
                android:viewportWidth="108"
                android:viewportHeight="108">
                <path
                    android:fillColor="#7C3AED"
                    android:pathData="M54,22 L80,37 L80,71 L54,86 L28,71 L28,37 Z" />
                <path
                    android:fillColor="#38BDF8"
                    android:pathData="M54,34 L69,43 L69,65 L54,74 L39,65 L39,43 Z" />
            </vector>
        """.trimIndent() + "\n"

        files["app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml"] = """
            <?xml version="1.0" encoding="utf-8"?>
            <adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
                <background android:drawable="@drawable/ic_launcher_background" />
                <foreground android:drawable="@drawable/ic_launcher_foreground" />
            </adaptive-icon>
        """.trimIndent() + "\n"

        files["app/src/main/res/mipmap-anydpi-v26/ic_launcher_round.xml"] = """
            <?xml version="1.0" encoding="utf-8"?>
            <adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
                <background android:drawable="@drawable/ic_launcher_background" />
                <foreground android:drawable="@drawable/ic_launcher_foreground" />
            </adaptive-icon>
        """.trimIndent() + "\n"

        // 6. Bundled web assets loaded securely via WebViewAssetLoader
        files["app/src/main/assets/www/index.html"] = project.indexHtml
        files["app/src/main/assets/www/styles.css"] = project.stylesCss
        files["app/src/main/assets/www/app.js"] = project.appJs

        // 7. GitHub Actions Cloud CI workflow to compile & verify genuine signed debug APK on Linux runner
        files[".github/workflows/android-apk-build.yml"] = buildCloudApkWorkflowYaml(slug)

        // 8. Build instructions README
        files["README-ANDROID.md"] = """
            # $safeAppName — Android Studio & Gradle Project

            Package ID: `$packageName`

            ## Build an Installable Debug APK Locally
            1. Open this folder directly in **Android Studio** (Hedgehog / Jellyfish / Ladybug or newer).
            2. Wait for Gradle Sync to download AndroidX dependencies.
            3. Choose **Build → Build Bundle(s) / APK(s) → Build APK(s)** (or run `gradle assembleDebug`).
            4. Your signed installable APK is written to:
               `app/build/outputs/apk/debug/app-debug.apk`

            ## Build in the Cloud (Free via GitHub Actions)
            Push this folder to a GitHub repository and run the **Compile Android Debug APK** workflow under Actions to download the compiled `.apk` artifact.

            ## Build via Freecode Cloud Build Service
            Open **Freecode AI → Settings** to connect either:
            - **GitHub Actions Cloud CI (Free, no server needed):** Enter your GitHub owner, repository name, and Personal Access Token (`repo` + `workflow` scopes). Freecode AI pushes this Gradle project to a temporary branch, compiles a verified debug `.apk` on `ubuntu-latest`, saves it to your phone, and deletes the temporary branch.
            - **Docker Gradle Build Service:** Deploy the included `/apk-build-service` Docker container (Android SDK 35 + Gradle 8.10.2 + JDK 17) and paste its HTTPS URL to enable direct **DOWNLOAD ANDROID APK** builds.
        """.trimIndent() + "\n"

        return AndroidStudioProject(
            applicationId = packageName,
            packageName = packageName,
            appName = safeAppName,
            files = files
        )
    }

    /**
     * Generates a complete GitHub Actions Linux workflow that installs JDK 17,
     * Android SDK Command Line Tools / Platform Tools / Build Tools 35.0.0, and Gradle 8.10.2,
     * auto-detects the Gradle project root, compiles assembleDebug, verifies APK magic bytes +
     * AndroidManifest.xml + DEX bytecode, and uploads the genuine APK as `freecode-debug-apk`.
     */
    fun buildCloudApkWorkflowYaml(slug: String): String = """
        name: Compile Android Debug APK ($slug)

        on:
          push:
            branches:
              - 'freecode-build-*'
          workflow_dispatch:

        permissions:
          contents: read

        jobs:
          build-apk:
            runs-on: ubuntu-latest
            timeout-minutes: 20

            steps:
              - name: Preparing project
                uses: actions/checkout@v4

              - name: Detect Android Gradle project root
                id: detect
                run: |
                  if [ -f "settings.gradle.kts" ] && [ -f "app/build.gradle.kts" ]; then
                    echo "dir=." >> "${'$'}GITHUB_OUTPUT"
                  elif [ -f "android-studio/settings.gradle.kts" ] && [ -f "android-studio/app/build.gradle.kts" ]; then
                    echo "dir=android-studio" >> "${'$'}GITHUB_OUTPUT"
                  elif [ -f "android/settings.gradle.kts" ] && [ -f "android/app/build.gradle.kts" ]; then
                    echo "dir=android" >> "${'$'}GITHUB_OUTPUT"
                  else
                    echo "::error::Missing Android Gradle project files (settings.gradle.kts and app/build.gradle.kts)."
                    exit 1
                  fi

              - name: Install Java JDK 17
                uses: actions/setup-java@v4
                with:
                  distribution: 'temurin'
                  java-version: '17'

              - name: Install Android SDK Command Line Tools
                uses: android-actions/setup-android@v3

              - name: Install Android SDK Platform & Build Tools
                run: |
                  yes | sdkmanager --licenses > /dev/null 2>&1 || true
                  sdkmanager "platform-tools" "platforms;android-35" "build-tools;35.0.0"

              - name: Installing dependencies (Gradle 8.10.2)
                uses: gradle/actions/setup-gradle@v4
                with:
                  gradle-version: '8.10.2'

              - name: Compiling Android application
                working-directory: ${'$'}{{ steps.detect.outputs.dir }}
                run: gradle assembleDebug --no-daemon --stacktrace

              - name: Signing APK and verifying package integrity
                working-directory: ${'$'}{{ steps.detect.outputs.dir }}
                run: |
                  APK_PATH="app/build/outputs/apk/debug/app-debug.apk"
                  if [ ! -f "${'$'}APK_PATH" ]; then
                    echo "::error::Gradle completed but ${'$'}APK_PATH was not found."
                    exit 1
                  fi
                  HEADER=$(od -An -tx1 -N4 "${'$'}APK_PATH" | tr -d ' \n')
                  if [ "${'$'}HEADER" != "504b0304" ]; then
                    echo "::error::Output file is not a valid APK archive (bad header: ${'$'}HEADER)."
                    exit 1
                  fi
                  ENTRIES=$(unzip -Z1 "${'$'}APK_PATH")
                  echo "${'$'}ENTRIES" | grep -qx "AndroidManifest.xml" || {
                    echo "::error::APK is missing AndroidManifest.xml."
                    exit 1
                  }
                  echo "${'$'}ENTRIES" | grep -qE "\.dex${'$'}" || {
                    echo "::error::APK is missing compiled DEX bytecode."
                    exit 1
                  }
                  ls -lh "${'$'}APK_PATH"

              - name: Upload verified debug APK artifact
                uses: actions/upload-artifact@v4
                with:
                  name: freecode-debug-apk
                  path: ${'$'}{{ steps.detect.outputs.dir }}/app/build/outputs/apk/debug/*.apk
                  if-no-files-found: error
                  retention-days: 7
    """.trimIndent() + "\n"

    private fun escapeKotlinString(raw: String): String = raw
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("$", "\\$")
        .replace("\n", " ")
        .replace("\r", " ")
}

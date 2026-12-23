import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.security.MessageDigest

// sherpa-onnx isn't on Maven Central: fetch its release AAR once and check its hash.
val sherpaVersion = "1.13.8"
val sherpaSha256 = "633c24321e06b1fe79feafa03ea16cbc0f8a286641e2da3559bac91bdb13bd96"
val sherpaAar = layout.projectDirectory.file("libs/sherpa-onnx-$sherpaVersion.aar").asFile

if (!sherpaAar.isFile) {
    sherpaAar.parentFile.mkdirs()
    val tmp = File(sherpaAar.path + ".part")
    uri("https://github.com/k2-fsa/sherpa-onnx/releases/download/v$sherpaVersion/sherpa-onnx-$sherpaVersion.aar")
        .toURL().openStream().use { input -> tmp.outputStream().use { input.copyTo(it) } }
    val digest = MessageDigest.getInstance("SHA-256").digest(tmp.readBytes())
        .joinToString("") { b -> "%02x".format(b) }
    check(digest == sherpaSha256) { "sherpa-onnx AAR checksum mismatch: $digest" }
    tmp.renameTo(sherpaAar)
}

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("app.cash.paparazzi")
}

kotlin {
    compilerOptions { jvmTarget = JvmTarget.JVM_17 }
}

android {
    namespace = "io.github.clementgre.inkey"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "io.github.clementgre.inkey"
        minSdk = 33
        targetSdk = 37
        versionCode = (project.findProperty("versionCode") as String?)?.toInt() ?: 1
        versionName = (project.findProperty("versionName") as String?) ?: "0.2.0"

        // sherpa-onnx ships native code for four ABIs; phones like the Galaxy S26 only need arm64.
        ndk { abiFilters += "arm64-v8a" }
    }

    // Release signing comes from CI secrets; without them the release APK is left unsigned.
    val keystore = System.getenv("INKEY_KEYSTORE_FILE")
    if (keystore != null) {
        signingConfigs {
            create("release") {
                storeFile = file(keystore)
                storePassword = System.getenv("INKEY_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("INKEY_KEY_ALIAS")
                keyPassword = System.getenv("INKEY_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Without CI secrets, sign with the debug key so the APK can still be sideloaded.
            signingConfig = signingConfigs.getByName(if (keystore != null) "release" else "debug")
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // Build settings for another kind of Java runtime, 5 MB of them.
    packaging { resources.excludes += "META-INF/native-image/**" }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

dependencies {
    implementation(project(":core"))

    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
    implementation("androidx.activity:activity-compose:1.13.0")

    // Styles for Bitwarden's inline autofill chips
    implementation("androidx.autofill:autofill:1.3.0")

    // Emoji panel
    implementation("androidx.emoji2:emoji2-emojipicker:1.7.0")

    // On-device speech recognition (Parakeet) and unpacking its model download
    implementation(files(sherpaAar))
    implementation("org.apache.commons:commons-compress:1.28.0")
    implementation("com.google.mlkit:genai-proofreading:1.0.0-beta1")
    // Reply suggestions and sentence endings (Gemini Nano)
    implementation("com.google.mlkit:genai-prompt:1.0.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-guava:1.10.2")
    // Writing model run by the app (Gemma), and the online ones with the person's own API key
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.21.0")
    implementation("com.anthropic:anthropic-java:3.24.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
}

import java.io.File

plugins {
    id("com.android.application")
    // The Flutter Gradle Plugin must be applied after the Android and Kotlin Gradle plugins.
    id("dev.flutter.flutter-gradle-plugin")
}

android {
    namespace = "com.ridebokking.ridebokking"
    compileSdk = flutter.compileSdkVersion
    ndkVersion = flutter.ndkVersion

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    defaultConfig {
        // TESTING build id. The Live app will use a different id and must never be built from this config.
        applicationId = "com.ridebokking.test"
        minSdk = maxOf(24, flutter.minSdkVersion)
        targetSdk = flutter.targetSdkVersion
        // Uses the version code from pubspec.yaml. When using split APKs, 1000 * ABI_VERSION
        // is added automatically by Flutter. (https://developer.android.com/studio/build/configure-apk-splits#configure-APK-versions)
        // You can force using the value of versionCode by specifying the `-P force-version-code-ignoring-abi=true`
        // flag during build.
        versionCode = flutter.versionCode
        versionName = flutter.versionName
    }

    // A fixed signing key lets each new APK install over the old one (same package and key keep the user's data).
    // It is used only when these environment variables are set (the cloud build sets them from GitHub secrets).
    // Without them the APK is signed with the local debug key, as before.
    val rbKeystore = System.getenv("RB_KEYSTORE_PATH")?.takeIf { it.isNotBlank() && File(it).exists() }
    signingConfigs {
        if (rbKeystore != null) {
            create("rbTesting") {
                storeFile = File(rbKeystore)
                storePassword = System.getenv("RB_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("RB_KEY_ALIAS")
                keyPassword = System.getenv("RB_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            // TESTING APK only. Not for Play Store / Live.
            signingConfig = signingConfigs.getByName(if (rbKeystore != null) "rbTesting" else "debug")
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
    }
}

flutter {
    source = "../.."
}

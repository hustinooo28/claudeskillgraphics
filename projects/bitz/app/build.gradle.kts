import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// Optional release signing: put storeFile/storePassword/keyAlias/keyPassword in
// ../keystore.properties (git-ignored). Without it, release builds use the debug key.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "app.bitz"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.bitz"
        minSdk = 26
        targetSdk = 35
        versionCode = 36
        versionName = "1.17.0"
    }

    // Two versions of the same app (same id, same features):
    // - github: downloaded from GitHub; updates itself from GitHub releases.
    // - play:   for the Play Store. Play installs the updates, so the self-updater isn't in it
    //           (Play's rules don't allow apps to install updates from anywhere else). It has the
    //           optional one-time "Support Bitz" purchase through Google Play Billing.
    flavorDimensions += "store"
    productFlavors {
        create("github") {
            dimension = "store"
            isDefault = true
            buildConfigField("boolean", "SELF_UPDATE", "true")
            buildConfigField("boolean", "SUPPORT_PURCHASE", "false")
        }
        create("play") {
            dimension = "store"
            buildConfigField("boolean", "SELF_UPDATE", "false")
            buildConfigField("boolean", "SUPPORT_PURCHASE", "true")
        }
    }

    signingConfigs {
        if (keystoreProps.isNotEmpty()) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Never fall back to the debug key: a debug-signed APK is a red flag for Play Protect and
            // would not update over the real one. Without keystore.properties the release is unsigned.
            signingConfig = if (keystoreProps.isNotEmpty()) signingConfigs.getByName("release") else null
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }
    // AGP 8.7's lint crashes reading Kotlin 2.4 code (a lint bug, "KaCallableMemberCall"). The unit and
    // screenshot tests still gate every release.
    lint { checkReleaseBuilds = false }
    packaging {
        jniLibs {
            // Bitzy's AI engine runs on 64-bit ARM phones only (unsupportedReason() says so on others), so
            // its 32-bit and x86_64 copies are left out. Compressed, to keep the download small.
            excludes += listOf("lib/armeabi-v7a/libLiteRt*.so", "lib/x86_64/libLiteRt*.so", "lib/x86_64/liblitertlm_jni.so")
            useLegacyPackaging = true
        }
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.systemProperty("roborazzi.test.record", "true")
            it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
        }
    }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("androidx.glance:glance-appwidget:1.1.1")
    implementation("androidx.core:core-splashscreen:1.0.1")
    // Installs the baseline profiles shipped with Compose so scrolling/animations are smooth from first launch.
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    // Bitzy's optional on-device language model (LiteRT-LM, Apache 2.0). Runs fully offline; the model
    // file is downloaded only if the user turns it on. No network calls, analytics or Play services.
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.20.1")
    // Play version only: the optional one-time "Support Bitz" purchase.
    "playImplementation"("com.android.billingclient:billing:8.3.0")
    // Billing pulls in Fragment 1.1 via Play services; the permission request needs 1.3+.
    "playImplementation"("androidx.fragment:fragment:1.8.5")

    // Screenshot tests (render screens on the JVM, no emulator needed)
    testImplementation("junit:junit:4.13.2")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.32.2")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.32.2")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

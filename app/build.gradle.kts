plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.personal.netcontrol"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.personal.netcontrol"
        minSdk = 24
        targetSdk = 35
        versionCode = 103
        versionName = "2.101.0"

        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs {
        // Reuse the existing debug keystore so current installs upgrade seamlessly in-place,
        // while enabling v1 + v2 + v3 schemes for maximum Android 7–16 installer compatibility.
        val existingDebugKeystore = file("${System.getProperty("user.home")}/.android/debug.keystore")
        if (existingDebugKeystore.exists()) {
            create("compatDebug") {
                storeFile = existingDebugKeystore
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            isDebuggable = false
            isJniDebuggable = false
            signingConfigs.findByName("compatDebug")?.let { signingConfig = it }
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
        compose = true
        buildConfig = true
    }

    val syncDebugSourceAssets by tasks.registering(Sync::class) {
        doFirst {
            val seen = mutableMapOf<String, String>()
            fileTree("src/main/java/com/personal/netcontrol") { include("**/*.kt") }.forEach { f ->
                val prev = seen.put(f.name, f.path)
                if (prev != null) {
                    throw GradleException("Duplicate Kotlin filename for flat debug assets/src: ${f.name}\n - $prev\n - ${f.path}")
                }
            }
        }
        from("src/main/java/com/personal/netcontrol") {
            include("**/*.kt")
            eachFile {
                path = "src/${name}"
            }
            includeEmptyDirs = false
        }
        into(layout.buildDirectory.dir("generated/debugSourceAssets"))
    }

    sourceSets {
        getByName("debug") {
            assets.srcDir(syncDebugSourceAssets.map { it.destinationDir })
        }
    }

    packaging {
        jniLibs {
            useLegacyPackaging = false
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "/META-INF/versions/*/OSGI-INF/MANIFEST.MF"
            excludes += "/META-INF/BCKEY.DSA"
            excludes += "/META-INF/BCKEY.SF"
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.navigation:navigation-compose:2.8.3")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.google.zxing:core:3.5.3")
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("org.bouncycastle:bcprov-jdk18on:1.87")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
}

import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val signing = Properties().apply {
    val path = providers.gradleProperty("chegoume.signing").getOrElse("${System.getProperty("user.home")}/ChegouMe-firma/keystore.properties")
    val text = providers.fileContents(layout.projectDirectory.file(path)).asText.orNull
    if (text != null) load(text.reader())
}

android {
    namespace = "io.github.nikonytal.chegoume"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "io.github.nikonytal.chegoume"
        minSdk = 24
        targetSdk = 37
        versionCode = 3
        versionName = "1.1.1"

        ndk { abiFilters += if (project.hasProperty("slim")) listOf("arm64-v8a") else listOf("arm64-v8a", "x86_64") }

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (signing.containsKey("storeFile")) create("chegoume") {
            storeFile = file(signing.getProperty("storeFile"))
            storePassword = signing.getProperty("storePassword")
            keyAlias = signing.getProperty("keyAlias")
            keyPassword = signing.getProperty("keyPassword")
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("chegoume") ?: signingConfigs.getByName("debug")
            optimization {
                enable = true
                keepRules {
                    files.add(getDefaultProguardFile("proguard-android-optimize.txt"))
                    files.add(file("proguard-rules.pro"))
                }
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    packaging {
        jniLibs { useLegacyPackaging = true }
        resources { excludes += listOf("DebugProbesKt.bin", "META-INF/*.version", "META-INF/**/*.kotlin_module", "kotlin-tooling-metadata.json") }
    }
    androidResources { localeFilters += listOf("es", "gl") }
    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(libs.maplibre.android)
    implementation(libs.zxing.core)
    implementation(libs.okhttp)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
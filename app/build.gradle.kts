import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

fun propertiesOf(path: String): Properties? = rootProject.file(path).takeIf { it.isFile }?.let { file ->
    Properties().apply { file.reader(Charsets.UTF_8).use { load(it) } }
}

/** Optional second edition with its own name, id suffix and start language. Not part of the repository. */
val extraEdition = propertiesOf("private-flavor.properties")

/** Optional signing data: signing/signing.properties next to the key stores. Not part of the repository. */
val signingData = propertiesOf("signing/signing.properties")

android {
    namespace = "app.sounddownloader"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "app.sounddownloader"
        minSdk = 29
        targetSdk = 37
        versionCode = 4
        versionName = "4.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    androidResources {
        localeFilters += listOf("en", "de", "zh", "hi", "es", "fr", "ar", "bn", "pt", "ru", "ur")
    }

    signingConfigs {
        listOf("github", "privat").forEach { name ->
            val store = signingData?.getProperty("$name.storeFile") ?: return@forEach
            create(name) {
                storeFile = rootProject.file("signing/$store")
                storePassword = signingData.getProperty("$name.storePassword")
                keyAlias = signingData.getProperty("$name.keyAlias")
                keyPassword = signingData.getProperty("$name.keyPassword")
            }
        }
    }

    flavorDimensions += "edition"
    productFlavors {
        create("github") {
            dimension = "edition"
            isDefault = true
            resValue("string", "app_name", "Sound Downloader")
            buildConfigField("String", "DEFAULT_LANGUAGE", "\"en\"")
            buildConfigField("boolean", "ASK_LANGUAGE", "true")
            buildConfigField("String", "LOG_LANGUAGE", "\"\"")
            signingConfig = signingConfigs.findByName("github")
        }
        if (extraEdition != null) create("privat") {
            dimension = "edition"
            applicationIdSuffix = extraEdition.getProperty("idSuffix")
            resValue("string", "app_name", extraEdition.getProperty("appName"))
            buildConfigField("String", "DEFAULT_LANGUAGE", "\"${extraEdition.getProperty("defaultLanguage")}\"")
            buildConfigField("boolean", "ASK_LANGUAGE", extraEdition.getProperty("askLanguage"))
            buildConfigField("String", "LOG_LANGUAGE", "\"${extraEdition.getProperty("logLanguage")}\"")
            signingConfig = signingConfigs.findByName("privat")
        }
    }

    buildTypes {
        release {
            // Not minified on purpose: the released app contains exactly the code the tests run.
            isMinifyEnabled = false
        }
    }

    sourceSets {
        listOf("test", "androidTest").forEach { getByName(it).kotlin.directories += "src/sharedTest/java" }
    }

    buildFeatures {
        compose = true
        buildConfig = true
        resValues = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources.excludes += setOf("META-INF/{AL2.0,LGPL2.1}", "META-INF/versions/**", "META-INF/*.version")
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all { test ->
                test.maxHeapSize = "2g"
                test.systemProperty("robolectric.graphicsMode", "NATIVE")
                test.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
                listOf("roborazzi.test.record", "screenshotDir", "chromium").forEach { key ->
                    (project.findProperty(key) as String?)?.let { test.systemProperty(key, it) }
                }
                (project.findProperty("robolectricRepo") as String?)?.let {
                    test.systemProperty("robolectric.dependency.repo.url", it)
                    test.systemProperty("robolectric.dependency.repo.id", "mirror")
                }
            }
        }
    }

    lint {
        disable += setOf("AppBundleLocaleChanges", "PluralsCandidate", "UseKtx")
        abortOnError = true
        checkReleaseBuilds = false
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)
    implementation(libs.lifecycle.compose)
    implementation(libs.coroutines.android)
    implementation(libs.jsoup)
    implementation(libs.documentfile)
    implementation(libs.webkit)

    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.okhttp)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.compose.ui.test)
    debugImplementation(libs.compose.ui.test.manifest)

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.compose.ui.test)
    androidTestImplementation(libs.okhttp)
    androidTestImplementation(libs.okhttp.mockwebserver)
}

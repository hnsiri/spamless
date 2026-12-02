plugins {
    id("com.android.application")
}

// CI stamps the version from the tag with -PversionName=1.2.3.
val ver = (findProperty("versionName") as String?) ?: "0.0.1"
val (maj, min, pat) = ver.split(".").map { it.takeWhile(Char::isDigit).toInt() }

android {
    namespace = "io.github.hnsiri.spamless"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.hnsiri.spamless"
        minSdk = 28
        targetSdk = 37
        versionName = ver
        versionCode = maj * 10000 + min * 100 + pat
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // The device test reads each <lang>.json and <lang>.tests.json as assets.
    sourceSets["androidTest"].assets.srcDir("../../patterns")

    // Release signing only when the key is given (release.yml); local release builds stay unsigned.
    System.getenv("SPAMLESS_KEYSTORE")?.let { path ->
        signingConfigs.create("release") {
            storeFile = file(path)
            storePassword = System.getenv("SPAMLESS_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("SPAMLESS_KEY_ALIAS")
            keyPassword = System.getenv("SPAMLESS_KEY_PASSWORD")
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// JVM tests read ../../patterns; declare it so an edited list re-runs them.
tasks.withType<Test>().configureEach { inputs.dir("../../patterns") }

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20260814")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
}

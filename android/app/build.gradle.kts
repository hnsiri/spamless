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
    }

    buildTypes {
        release {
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

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20260814")
}

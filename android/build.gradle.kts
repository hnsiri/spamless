plugins {
    id("com.android.application") version "9.5.3" apply false
    // AGP 9 has Kotlin built in; this only pins the Kotlin compiler to the latest release.
    id("org.jetbrains.kotlin.android") version "2.4.21" apply false
}

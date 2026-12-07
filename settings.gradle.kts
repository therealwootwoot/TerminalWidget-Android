pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
    plugins {
        id("com.android.application") version "8.7.3"
        id("org.jetbrains.kotlin.android") version "2.1.0"
        id("org.jetbrains.kotlin.jvm") version "2.1.0"
        id("org.jetbrains.kotlin.plugin.compose") version "2.1.0"
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "TerminalWidgetAndroid"

// core = pure Kotlin logic (no Android, testable on any JVM)
include(":core")
// TW_CORE_ONLY=1 builds and tests only the core, without the Android SDK
if (System.getenv("TW_CORE_ONLY") == null) {
    include(":app")
}

pluginManagement {
    // Kotlin 2.4 needs R8 9.1.29 or newer; use a published 9.1 patch release
    // while retaining AGP 8.13 and its resource-shrinking integration.
    buildscript {
        repositories { google(); mavenCentral() }
        dependencies { classpath("com.android.tools:r8:9.1.57") }
    }
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
    resolutionStrategy {
        eachPlugin {
            // Resolve Kotlin implementation modules directly. The failed hosted
            // help run could not resolve the Android plugin marker artifact.
            val module = when (requested.id.id) {
                "org.jetbrains.kotlin.android" -> "kotlin-gradle-plugin"
                "org.jetbrains.kotlin.plugin.serialization" -> "kotlin-serialization"
                "org.jetbrains.kotlin.plugin.compose" -> "compose-compiler-gradle-plugin"
                else -> null
            }
            if (module != null) {
                useModule("org.jetbrains.kotlin:$module:${requested.version ?: "2.4.21"}")
            }
        }
    }
    plugins {
        id("com.android.application") version "8.13.2"
        id("org.jetbrains.kotlin.android") version "2.4.21"
        id("com.google.devtools.ksp") version "2.3.14"
        // 2.58 is the last Hilt plugin line supporting AGP 8.
        id("com.google.dagger.hilt.android") version "2.58"
        id("org.jetbrains.kotlin.plugin.serialization") version "2.4.21"
        id("org.jetbrains.kotlin.plugin.compose") version "2.4.21"
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "Rushd Patients"
include(":app")

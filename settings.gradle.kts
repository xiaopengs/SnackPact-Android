pluginManagement {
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
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // Tesseract4Android（Apache-2.0 开源 OCR）发布在 JitPack
        maven { url = uri("https://jitpack.io") }
    }
}

rootProject.name = "SnackPact"

include(":app")
include(":core:common")
include(":core:model")
include(":core:domain")
include(":core:network")
include(":core:data")
include(":core:ocr")
include(":core:designsystem")
include(":core:ui")
include(":feature:auth")
include(":feature:dashboard")
include(":feature:history")
include(":feature:weight")
include(":feature:settings")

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
        // Local libusbdac fork (UAC1 volume-range gate fix), via publishToMavenLocal
        mavenLocal()
        google()
        mavenCentral()
        // libusbdac (direct USB DAC output) is published on JitPack
        maven("https://jitpack.io")
    }
}

rootProject.name = "Music"
include(":app")

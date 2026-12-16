pluginManagement {
    // The Aliyun mirrors exist for the local build host on CN network. GitHub Actions
    // runners sit overseas where the mirrors are slow and have been observed to break
    // plugin resolution entirely, so only use them when not running on CI.
    includeBuild("build-logic")
    repositories {
        if (System.getenv("CI") == null) {
            maven { url = uri("https://maven.aliyun.com/repository/gradle-plugin") }
            maven { url = uri("https://maven.aliyun.com/repository/google") }
            maven { url = uri("https://maven.aliyun.com/repository/public") }
        } else {
            // Maven Central rate-limits shared GitHub Actions runner IPs (HTTP 429),
            // so on CI resolve the central artifacts from Google's official mirror,
            // which is fast and unmetered from Actions runners.
            maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2/") }
        }
        gradlePluginPortal()
        google()
        mavenCentral()
    }
}

@Suppress("UnstableApiUsage")
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        // Aliyun mirrors first: services.gradle.org / repo.maven.apache.org are
        // slow or unreachable from this build host (CN network). Order matters:
        // the first hit wins, google() and mavenCentral() stay as fallbacks for
        // anything the mirrors have not synced yet.
        if (System.getenv("CI") == null) {
            maven { url = uri("https://maven.aliyun.com/repository/google") }
            maven { url = uri("https://maven.aliyun.com/repository/public") }
        } else {
            // see pluginManagement above: Maven Central 429s Actions runner IPs
            maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2/") }
        }
        google()
        mavenCentral()
    }
}

rootProject.name = "fcitx5-android"

include(":lib:common")
include(":lib:fcitx5")
include(":lib:fcitx5-lua")
include(":lib:libime")
include(":lib:fcitx5-chinese-addons")
include(":lib:rime")
include(":codegen")
include(":app")
include(":lib:plugin-base")
include(":plugin:anthy")
include(":plugin:clipboard-filter")
include(":plugin:unikey")

include(":plugin:hangul")
include(":plugin:chewing")
include(":plugin:sayura")
include(":plugin:jyutping")
include(":plugin:thai")

dependencyResolutionManagement {
    @Suppress("UnstableApiUsage")
    repositories {
        // Aliyun mirrors first: gradlePluginPortal()/repo.maven.apache.org are slow or
        // unreachable from this build host (CN network), and this included build resolving
        // against them makes the whole configure step hang for tens of minutes.
        // Only use them off-CI: GitHub Actions runners sit overseas where the mirrors
        // are slow and have been observed to break dependency resolution entirely.
        if (System.getenv("CI") == null) {
            maven { url = uri("https://maven.aliyun.com/repository/gradle-plugin") }
            maven { url = uri("https://maven.aliyun.com/repository/google") }
            maven { url = uri("https://maven.aliyun.com/repository/public") }
        } else {
            // Maven Central rate-limits shared GitHub Actions runner IPs (HTTP 429);
            // use Google's official central mirror instead on CI.
            maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2/") }
        }
        google()
        mavenCentral()
        gradlePluginPortal()
    }
    versionCatalogs {
        create("libs") {
            from(files("../gradle/libs.versions.toml"))
        }
    }
}

rootProject.name = "build-logic"
include(":convention")
dependencyResolutionManagement {
    @Suppress("UnstableApiUsage")
    repositories {
        // Aliyun mirrors first: gradlePluginPortal()/repo.maven.apache.org are slow or
        // unreachable from this build host (CN network), and this included build resolving
        // against them makes the whole configure step hang for tens of minutes.
        maven { url = uri("https://maven.aliyun.com/repository/gradle-plugin") }
        maven { url = uri("https://maven.aliyun.com/repository/google") }
        maven { url = uri("https://maven.aliyun.com/repository/public") }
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
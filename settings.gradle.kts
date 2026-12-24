pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

plugins {
    // 缺少 JDK 21 时由 Gradle 自动下载，保证本地与 CI 使用同一工具链
    id("org.gradle.toolchains.foojay-resolver-convention") version "0.8.0"
}

rootProject.name = "bms-platform"

// 模块清单见 architecture.md 8.1 与 dev-conventions.md 1
include(":shared-lib")
include(":timeseries-lib")
include(":platform-server")
include(":ingest-service")
include(":edge-gateway")

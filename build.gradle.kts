plugins {
    alias(libs.plugins.spring.boot) apply false
}

subprojects {
    repositories {
        mavenCentral()
    }

    // 安全基线（T72）：Spring Boot BOM 管理的版本可能落后于安全公告的修复版本，
    // 这里统一抬升 Tomcat 与 Netty 到当前 10.1.x / 4.1.x 的最新修复版本。
    // 两者都保持在同一大版本线内，与 Spring Boot 3.5 兼容。
    configurations.all {
        resolutionStrategy.eachDependency {
            if (requested.group == "org.apache.tomcat.embed") {
                useVersion("10.1.63")
            }
            if (requested.group == "io.netty") {
                useVersion("4.1.137.Final")
            }
            // Gradle 8.10 内置的 junit-platform-launcher 与 JUnit 5.13 不兼容
            // （报 OutputDirectoryProvider not available），固定到 5.11.x 版本线。
            if (requested.group == "org.junit.jupiter") {
                useVersion("5.11.4")
            }
            if (requested.group == "org.junit.platform") {
                useVersion("1.11.4")
            }
        }
    }

    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
        testLogging {
            events("failed")
            exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        }
    }
}

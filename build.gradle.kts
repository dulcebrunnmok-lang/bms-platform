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

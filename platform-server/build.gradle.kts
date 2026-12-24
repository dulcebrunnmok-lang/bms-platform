plugins {
    java
    alias(libs.plugins.spring.boot)
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

dependencies {
    implementation(platform(libs.spring.boot.bom))
    implementation(project(":shared-lib"))
    implementation(libs.spring.boot.starter.web)
    implementation(libs.spring.boot.starter.validation)
    implementation(libs.spring.boot.starter.actuator)
    implementation(libs.mybatis.plus.spring.boot3.starter)
    implementation(libs.json.schema.validator)
    implementation(libs.logstash.logback.encoder)
    // TDengine 访问：只有 timeseries.infra 使用（dev-conventions 2.1-4），驱动只在运行期需要
    runtimeOnly(libs.taos.jdbc.driver)

    testImplementation(libs.spring.boot.starter.test)
    testImplementation(libs.archunit.junit5)
    testImplementation(libs.h2)
    testImplementation(libs.testcontainers.junit.jupiter)
}

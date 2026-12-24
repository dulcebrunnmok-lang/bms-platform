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
    implementation(libs.spring.boot.starter)
    implementation(libs.spring.boot.starter.validation)
    implementation(libs.jackson.databind)

    // MQTT 5（TLS、遗嘱、QoS1）与断线缓存（SQLite WAL）
    implementation(libs.paho.mqttv5)
    implementation(libs.sqlite.jdbc)

    testImplementation(libs.spring.boot.starter.test)
}

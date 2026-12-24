plugins {
    java
    alias(libs.plugins.spring.boot)
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

// MQTT 契约是唯一来源（契约优先）：构建时复制到 classpath:mqtt/，运行时校验上行消息。
tasks.processResources {
    from(rootProject.file("contracts/mqtt")) {
        into("mqtt")
    }
}

dependencies {
    implementation(platform(libs.spring.boot.bom))
    implementation(project(":shared-lib"))
    // 时序写入统一走 TimeSeriesRepository（dev-conventions 2.1-4），与平台共用实现
    implementation(project(":timeseries-lib"))
    implementation(libs.spring.boot.starter)
    implementation(libs.spring.boot.starter.web)
    implementation(libs.spring.boot.starter.validation)
    implementation(libs.spring.boot.starter.actuator)
    // 实时快照与变化事件（domain-model 第 11 节）
    implementation(libs.spring.boot.starter.data.redis)
    implementation(libs.micrometer.registry.prometheus)
    // MQTT 5 上行消费（共享订阅、QoS1、手动 ACK）
    implementation(libs.paho.mqttv5)
    // 上行消息 JSON Schema 校验
    implementation(libs.json.schema.validator)
    implementation(libs.jackson.databind)
    implementation(libs.logstash.logback.encoder)
    // 两个数据源的连接池（元数据 PostgreSQL / 时序 TDengine）
    implementation(libs.hikari)
    // 点位元数据只读访问（PostgreSQL）与时序写入（TDengine）驱动
    runtimeOnly(libs.postgresql)
    runtimeOnly(libs.taos.jdbc.driver)

    testImplementation(libs.spring.boot.starter.test)
    testImplementation(libs.h2)
}

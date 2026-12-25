plugins {
    java
    alias(libs.plugins.spring.boot)
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

// JSONB 字段的 Schema 校验以 contracts/schemas 为唯一来源（domain-model 1.2），
// 构建时复制到 classpath:schemas/ 下，运行时由 JsonSchemaValidator.classpath("schemas") 加载。
tasks.processResources {
    from(rootProject.file("contracts/schemas")) {
        into("schemas")
    }
}

dependencies {
    implementation(platform(libs.spring.boot.bom))
    implementation(project(":shared-lib"))
    // 时序访问统一封装在 TimeSeriesRepository（timeseries-lib），驱动随该模块运行期传递
    implementation(project(":timeseries-lib"))
    implementation(libs.spring.boot.starter.web)
    implementation(libs.spring.boot.starter.validation)
    implementation(libs.spring.boot.starter.aop)
    implementation(libs.spring.boot.starter.actuator)
    implementation(libs.spring.boot.starter.security)
    // 实时值快照（domain-model 第 11 节：键 rt:pt:{pointId}，由 M04 写入）
    implementation(libs.spring.boot.starter.data.redis)
    // STOMP 实时推送（api-design.md 第 5 节）
    implementation(libs.spring.boot.starter.websocket)
    // JWT（Nimbus）与 @PreAuthorize 权限校验，见 api-design.md 第 2 节
    implementation(libs.spring.boot.starter.oauth2.resource.server)
    implementation(libs.mybatis.plus.spring.boot3.starter)
    // 多租户 SQL 解析（T04）：MyBatis-Plus 3.5.9+ 拆分的 JSqlParser 模块
    implementation(libs.mybatis.plus.jsqlparser)
    implementation(libs.flyway.core)
    runtimeOnly(libs.flyway.database.postgresql)
    // 运行期数据库驱动：此前仅在 testImplementation 中声明，容器化后启动会因缺少驱动失败
    runtimeOnly(libs.postgresql)
    runtimeOnly(libs.taos.jdbc.driver)
    implementation(libs.mapstruct)
    annotationProcessor(libs.mapstruct.processor)
    implementation(libs.json.schema.validator)
    // 点位批量导入导出（T15）：Excel（.xlsx）模板与校验报告
    implementation(libs.poi.ooxml)
    implementation(libs.logstash.logback.encoder)
    // 控制指令下发与回执（M06，mqtt-protocol.md 7）
    implementation(libs.paho.mqttv5)

    testImplementation(libs.spring.boot.starter.test)
    testImplementation(libs.archunit.junit5)
    testImplementation(libs.h2)
    testImplementation(libs.postgresql)
    testImplementation(libs.testcontainers.junit.jupiter)
    testImplementation(libs.testcontainers.postgresql)
}

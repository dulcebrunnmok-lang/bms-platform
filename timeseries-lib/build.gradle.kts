plugins {
    `java-library`
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

// 时序访问层（domain-model 第 10 节）：TimeSeriesRepository 接口与 TDengine 实现。
// 独立成库是因为 platform-server（M05 查询）与 ingest-service（M04 写入）都需要访问时序库，
// 而 dev-conventions 2.1-4 要求 TDengine 驱动只出现在 timeseries.infra 中。
dependencies {
    implementation(platform(libs.spring.boot.bom))
    api(libs.spring.jdbc)
    // 只有 timeseries.infra 引用 TDengine 驱动（dev-conventions 2.1-4），且只在运行期需要
    runtimeOnly(libs.taos.jdbc.driver)

    testImplementation(libs.spring.boot.starter.test)
    testImplementation(libs.testcontainers.junit.jupiter)
}

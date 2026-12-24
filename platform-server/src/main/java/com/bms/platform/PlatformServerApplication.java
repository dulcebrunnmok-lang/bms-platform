package com.bms.platform;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 平台核心服务入口（模块化单体，M01~M12）。
 *
 * <p>模块包结构见 dev-conventions.md 2：每个业务模块包含 api / web / app / domain / infra 五层，
 * 模块之间只能引用对方的 api 包。
 */
@SpringBootApplication
public class PlatformServerApplication {

    public static void main(String[] args) {
        SpringApplication.run(PlatformServerApplication.class, args);
    }
}

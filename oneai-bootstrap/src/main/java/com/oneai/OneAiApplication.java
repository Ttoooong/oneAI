package com.oneai;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * oneAI 服务启动入口。
 *
 * <p>{@code @EnableScheduling} 供工作流定时触发器与网页数据源增量同步使用。
 */
@SpringBootApplication(scanBasePackages = "com.oneai")
@EnableScheduling
public class OneAiApplication {

    public static void main(String[] args) {
        SpringApplication.run(OneAiApplication.class, args);
    }
}

package com.oneai;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * oneAI 服务启动入口。
 */
@SpringBootApplication(scanBasePackages = "com.oneai")
public class OneAiApplication {

    public static void main(String[] args) {
        SpringApplication.run(OneAiApplication.class, args);
    }
}

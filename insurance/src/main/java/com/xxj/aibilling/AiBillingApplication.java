package com.xxj.aibilling;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@MapperScan("com.xxj.aibilling.mapper")
@EnableScheduling
public class AiBillingApplication {

    public static void main(String[] args) {
        SpringApplication.run(AiBillingApplication.class, args);
    }
}

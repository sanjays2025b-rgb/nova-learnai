package com.capilearnai;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class CapiLearnAiApplication {

    public static void main(String[] args) {
        SpringApplication.run(CapiLearnAiApplication.class, args);
    }
}

package com.banklab.calculator;

import com.banklab.calculator.config.CalculatorProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/**
 * Starting point of the FD Calculator backend.
 * Running this class starts a small web server on port 8082.
 */
@SpringBootApplication
@EnableConfigurationProperties(CalculatorProperties.class)
public class CalculatorServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(CalculatorServiceApplication.class, args);
    }
}

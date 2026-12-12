package com.assetproof;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/*
 * Authentication is JWT-only (see security package), so Spring Boot's default in-memory user, which logs a
 * "generated security password" at startup, is not wanted.
 */
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
@ConfigurationPropertiesScan
public class AssetProofApplication {

    public static void main(String[] args) {
        SpringApplication.run(AssetProofApplication.class, args);
    }
}

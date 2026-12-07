package com.example.demo.attachments.config;

import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.springframework.context.annotation.Configuration;

import jakarta.annotation.PostConstruct;

@Configuration
public class ZipSecurityConfig {

    @PostConstruct
    public void configureZipSecurity() {
        ZipSecureFile.setMinInflateRatio(0.01);
        ZipSecureFile.setMaxEntrySize(20L * 1024 * 1024);
        ZipSecureFile.setMaxFileCount(100);
        ZipSecureFile.setMaxTextSize(10L * 1024 * 1024);
    }
}
package com.workhours.config;

import io.minio.MinioClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(MinioProperties.class)
@ConditionalOnProperty(name = "app.storage.mode", havingValue = "minio")
public class MinioConfig {

    @Bean
    public MinioClient minioClient(MinioProperties p) {
        return MinioClient.builder()
                .endpoint(normalizeMinioEndpoint(p.getEndpoint()))
                .credentials(p.getAccessKey(), p.getSecretKey())
                .build();
    }

    /**
     * MinIO Java SDK 需要带协议的完整 URL；仅主机:端口时补全 http://，否则可能报 Failed to connect to /IP:9000。
     */
    static String normalizeMinioEndpoint(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("app.minio.endpoint 不能为空");
        }
        String t = raw.trim().replaceAll("/+$", "");
        if (!t.matches("(?i)^https?://.*")) {
            t = "http://" + t;
        }
        return t;
    }
}

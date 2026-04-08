package com.workhours.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 文件存储：local（本机目录，便于无 MinIO 测试）或 minio。
 */
@Data
@ConfigurationProperties(prefix = "app.storage")
public class AppStorageProperties {

    /**
     * local | minio
     */
    private String mode = "local";

    private final Local local = new Local();

    @Data
    public static class Local {
        /**
         * 本地文件根目录（相对运行目录或绝对路径）
         */
        private String root = "./data/local-files";
    }
}

package com.workhours.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Data
@ConfigurationProperties(prefix = "app.minio")
public class MinioProperties {
    /**
     * MinIO S3 API 地址，供服务端 {@link io.minio.MinioClient} 使用。
     * 与 MinIO 同机部署时建议 {@code http://127.0.0.1:9000}，避免只监听回环或未对网卡开放时连局域网 IP 失败。
     */
    private String endpoint;
    /**
     * 可选。生成给浏览器访问的对象直链前缀（上传接口返回的 url、302 跳转等）。
     * 不填则与 {@link #endpoint} 相同。
     */
    private String publicEndpoint;
    private String accessKey;
    private String secretKey;
    private String bucket = "workhours";

    /** 去掉尾部斜杠的对外基址，用于拼接桶与 objectKey。 */
    public String publicBaseUrl() {
        String base = (publicEndpoint != null && !publicEndpoint.isBlank()) ? publicEndpoint : endpoint;
        if (base == null) {
            return "";
        }
        return base.replaceAll("/$", "");
    }
}

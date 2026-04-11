package com.workhours.service;

import com.workhours.config.MinioProperties;
import io.minio.BucketExistsArgs;
import io.minio.GetObjectArgs;
import io.minio.GetObjectResponse;
import io.minio.GetPresignedObjectUrlArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.StatObjectArgs;
import io.minio.StatObjectResponse;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import jakarta.annotation.PostConstruct;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.storage.mode", havingValue = "minio")
public class MinioStorageService {

    private static final Logger log = LoggerFactory.getLogger(MinioStorageService.class);

    private final MinioClient minioClient;
    private final MinioProperties props;

    /**
     * 启动时尝试建桶；MinIO 未启动时不阻塞应用（上传时仍会重试）。
     */
    @PostConstruct
    public void tryEnsureBucketOnStartup() {
        try {
            ensureBucketInternal();
            log.info("MinIO 已就绪: {}", props.getEndpoint());
        } catch (Exception e) {
            log.warn("MinIO 暂不可用 ({})，应用仍会继续启动；需要上传文件时请启动 MinIO。原因: {}",
                    props.getEndpoint(), e.getMessage());
        }
    }

    private synchronized void ensureBucketInternal() throws Exception {
        String b = props.getBucket();
        boolean ok = minioClient.bucketExists(BucketExistsArgs.builder().bucket(b).build());
        if (!ok) {
            minioClient.makeBucket(MakeBucketArgs.builder().bucket(b).build());
        }
    }

    public String putObject(String objectKey, byte[] data, String contentType) throws Exception {
        ensureBucketInternal();
        minioClient.putObject(
                PutObjectArgs.builder()
                        .bucket(props.getBucket())
                        .object(objectKey)
                        .stream(new ByteArrayInputStream(data), data.length, -1)
                        .contentType(contentType != null ? contentType : "application/octet-stream")
                        .build());
        return objectKey;
    }

    /** 从临时文件流式上传，避免大文件一次性读入内存。 */
    public String putObjectFromFile(String objectKey, Path file, String contentType) throws Exception {
        ensureBucketInternal();
        long size = Files.size(file);
        try (InputStream in = Files.newInputStream(file)) {
            minioClient.putObject(
                    PutObjectArgs.builder()
                            .bucket(props.getBucket())
                            .object(objectKey)
                            .stream(in, size, -1)
                            .contentType(contentType != null ? contentType : "application/octet-stream")
                            .build());
        }
        return objectKey;
    }

    public String newObjectKey(String prefix, String suffix) {
        return prefix + "/" + UUID.randomUUID() + (suffix != null ? suffix : "");
    }

    public String presignedGetUrl(String objectKey) throws Exception {
        ensureBucketInternal();
        return minioClient.getPresignedObjectUrl(
                GetPresignedObjectUrlArgs.builder()
                        .method(io.minio.http.Method.GET)
                        .bucket(props.getBucket())
                        .object(objectKey)
                        .expiry(1, TimeUnit.HOURS)
                        .build());
    }

    public String publicUrl(String objectKey) {
        String ep = props.publicBaseUrl();
        return ep + "/" + props.getBucket() + "/" + objectKey;
    }

    /**
     * 对象是否存在于当前桶（用于去重后校验，避免库里有记录但 MinIO 已清空/换桶导致 “Object does not exist”）。
     */
    public boolean objectExists(String objectKey) {
        if (objectKey == null || objectKey.isBlank()) {
            return false;
        }
        try {
            ensureBucketInternal();
            minioClient.statObject(
                    StatObjectArgs.builder().bucket(props.getBucket()).object(objectKey).build());
            return true;
        } catch (Exception e) {
            log.debug("MinIO 对象不存在或无法访问: {} — {}", objectKey, e.getMessage());
            return false;
        }
    }

    /** 读取对象大小与类型（用于带 Content-Disposition 的代理下载）。 */
    public StatObjectResponse statObject(String objectKey) throws Exception {
        ensureBucketInternal();
        return minioClient.statObject(
                StatObjectArgs.builder().bucket(props.getBucket()).object(objectKey).build());
    }

    /** 将对象完整写入输出流（HTTP 代理下载；大文件由流式传输）。 */
    public void streamObjectToOutputStream(String objectKey, OutputStream out) throws Exception {
        ensureBucketInternal();
        try (GetObjectResponse r =
                     minioClient.getObject(
                             GetObjectArgs.builder().bucket(props.getBucket()).object(objectKey).build())) {
            r.transferTo(out);
        }
    }

    /** 区间读取，供 HTTP Range / 视频 seek */
    public void streamObjectRangeToOutputStream(String objectKey, long offset, long length, OutputStream out)
            throws Exception {
        ensureBucketInternal();
        try (GetObjectResponse r =
                     minioClient.getObject(
                             GetObjectArgs.builder()
                                     .bucket(props.getBucket())
                                     .object(objectKey)
                                     .offset(offset)
                                     .length(length)
                                     .build())) {
            r.transferTo(out);
        }
    }
}

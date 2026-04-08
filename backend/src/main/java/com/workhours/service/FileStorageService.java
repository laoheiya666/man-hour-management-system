package com.workhours.service;

import com.workhours.common.BusinessException;
import com.workhours.config.AppStorageProperties;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

/**
 * 统一上传：local 写磁盘；minio 委托 {@link MinioStorageService}。
 */
@Service
@RequiredArgsConstructor
public class FileStorageService {

    private static final Logger log = LoggerFactory.getLogger(FileStorageService.class);

    private final AppStorageProperties storageProps;
    private final ObjectProvider<MinioStorageService> minioStorageProvider;

    private Path localRoot;

    @PostConstruct
    public void init() throws IOException {
        localRoot = Paths.get(storageProps.getLocal().getRoot()).toAbsolutePath().normalize();
        Files.createDirectories(localRoot);
        log.info("文件存储 mode={} 本地根目录: {}", storageProps.getMode(), localRoot);
    }

    public boolean isLocal() {
        return "local".equalsIgnoreCase(storageProps.getMode());
    }

    public String newObjectKey(String prefix, String ext) {
        return prefix + "/" + UUID.randomUUID() + (ext != null ? ext : "");
    }

    /** 将临时文件移动至本地存储（用于大文件上传，避免整文件读入内存）。 */
    public void putLocalObjectFromTempFile(String objectKey, Path tempFile) throws Exception {
        if (objectKey == null || objectKey.contains("..")) {
            throw new BusinessException("非法 objectKey");
        }
        if (!isLocal()) {
            throw new IllegalStateException("仅 local 模式可使用 putLocalObjectFromTempFile");
        }
        Path f = resolveSafe(objectKey);
        Files.createDirectories(f.getParent());
        Files.move(tempFile, f, StandardCopyOption.REPLACE_EXISTING);
    }

    public void putObject(String objectKey, byte[] data, String contentType) throws Exception {
        if (objectKey == null || objectKey.contains("..")) {
            throw new BusinessException("非法 objectKey");
        }
        if (isLocal()) {
            Path f = resolveSafe(objectKey);
            Files.createDirectories(f.getParent());
            Files.write(f, data);
            return;
        }
        MinioStorageService minio = minioStorageProvider.getIfAvailable();
        if (minio == null) {
            throw new IllegalStateException("当前为 minio 模式但未加载 MinioStorageService，请设置 app.storage.mode=minio 并配置 MinIO");
        }
        minio.putObject(objectKey, data, contentType);
    }

    public void streamLocalTo(String objectKey, OutputStream out) throws IOException {
        Path f = resolveSafe(objectKey);
        if (!Files.isRegularFile(f)) {
            throw new BusinessException("文件不存在");
        }
        Files.copy(f, out);
    }

    public long localFileSize(String objectKey) throws IOException {
        Path f = resolveSafe(objectKey);
        if (!Files.isRegularFile(f)) {
            throw new BusinessException("文件不存在");
        }
        return Files.size(f);
    }

    /**
     * 按字节区间输出本地文件（供 HTTP 206 Range 与视频拖拽进度条）。
     */
    public void streamLocalRange(String objectKey, long startInclusive, long length, OutputStream out) throws IOException {
        Path f = resolveSafe(objectKey);
        if (!Files.isRegularFile(f)) {
            throw new BusinessException("文件不存在");
        }
        try (InputStream in = Files.newInputStream(f)) {
            in.skipNBytes(startInclusive);
            byte[] buf = new byte[65536];
            long remaining = length;
            while (remaining > 0) {
                int n = in.read(buf, 0, (int) Math.min(buf.length, remaining));
                if (n < 0) {
                    break;
                }
                out.write(buf, 0, n);
                remaining -= n;
            }
        }
    }

    public void deleteLocalObject(String objectKey) {
        try {
            Path f = resolveSafe(objectKey);
            Files.deleteIfExists(f);
        } catch (IOException e) {
            log.warn("删除本地文件失败: {} {}", objectKey, e.getMessage());
        }
    }

    private Path resolveSafe(String objectKey) {
        Path p = localRoot.resolve(objectKey).normalize();
        if (!p.startsWith(localRoot)) {
            throw new BusinessException("非法路径");
        }
        return p;
    }

    public String publicUrl(String objectKey) {
        if (!isLocal()) {
            MinioStorageService minio = minioStorageProvider.getIfAvailable();
            return minio != null ? minio.publicUrl(objectKey) : "";
        }
        try {
            ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attrs != null) {
                return ServletUriComponentsBuilder.fromCurrentContextPath()
                        .path("/api/files/public")
                        .queryParam("k", objectKey)
                        .build()
                        .toUriString();
            }
        } catch (Exception e) {
            log.debug("无当前请求上下文: {}", e.getMessage());
        }
        return "/api/files/public?k=" + java.net.URLEncoder.encode(objectKey, java.nio.charset.StandardCharsets.UTF_8);
    }
}

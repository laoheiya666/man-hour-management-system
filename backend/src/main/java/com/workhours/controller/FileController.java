package com.workhours.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.workhours.common.BusinessException;
import com.workhours.common.R;
import com.workhours.entity.FileStorageDedup;
import com.workhours.mapper.FileStorageDedupMapper;
import com.workhours.service.FileStorageService;
import com.workhours.service.MinioStorageService;
import com.workhours.util.CurrentUser;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.InputStream;
import java.math.BigInteger;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/files")
@RequiredArgsConstructor
public class FileController {

    private final FileStorageService fileStorageService;
    private final FileStorageDedupMapper fileStorageDedupMapper;
    private final ObjectProvider<MinioStorageService> minioStorageProvider;

    @PostMapping("/upload")
    public R<Map<String, Object>> upload(
            @RequestParam("file") MultipartFile file,
            HttpServletRequest request
    ) throws Exception {
        CurrentUser.require();
        if (file == null || file.isEmpty()) {
            throw new BusinessException("请选择文件");
        }
        Path temp = Files.createTempFile("wh-up-", ".part");
        try {
            file.transferTo(temp);
            String hash = md5HexOfFile(temp);

            FileStorageDedup exist = fileStorageDedupMapper.selectById(hash);
            String objectKey;
            if (exist != null) {
                objectKey = exist.getObjectKey();
            } else {
                String ext = "";
                String fn = file.getOriginalFilename();
                if (fn != null && fn.contains(".")) {
                    ext = fn.substring(fn.lastIndexOf('.'));
                }
                objectKey = fileStorageService.newObjectKey("uploads", ext);
                String ct = file.getContentType() != null && !file.getContentType().isBlank()
                        ? file.getContentType()
                        : "application/octet-stream";
                if (fileStorageService.isLocal()) {
                    fileStorageService.putLocalObjectFromTempFile(objectKey, temp);
                    temp = null;
                } else {
                    MinioStorageService minio = minioStorageProvider.getIfAvailable();
                    if (minio == null) {
                        throw new BusinessException("对象存储未就绪，无法上传");
                    }
                    minio.putObjectFromFile(objectKey, temp, ct);
                }
                FileStorageDedup d = new FileStorageDedup();
                d.setFileHash(hash);
                d.setObjectKey(objectKey);
                d.setContentType(ct);
                d.setCreatedAt(LocalDateTime.now());
                fileStorageDedupMapper.insert(d);
            }

            String url = buildPublicUrl(request, objectKey);
            Map<String, Object> m = new HashMap<>();
            m.put("hash", hash);
            m.put("objectKey", objectKey);
            m.put("url", url);
            return R.ok(m);
        } finally {
            if (temp != null) {
                Files.deleteIfExists(temp);
            }
        }
    }

    private static String md5HexOfFile(Path p) throws Exception {
        MessageDigest md = MessageDigest.getInstance("MD5");
        try (InputStream in = Files.newInputStream(p)) {
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) >= 0) {
                md.update(buf, 0, n);
            }
        }
        return String.format("%032x", new BigInteger(1, md.digest()));
    }

    /**
     * 本地模式：直接读磁盘；MinIO 模式：重定向到桶 URL（与 upload 返回的 url 一致）。
     * 本地模式支持 Range 请求（206），以便浏览器对视频进度条 seek。
     */
    @GetMapping("/public")
    public void publicFile(
            @RequestParam("k") String objectKey,
            HttpServletRequest request,
            HttpServletResponse response
    ) throws Exception {
        if (objectKey == null || objectKey.contains("..")) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }
        if (!fileStorageService.isLocal()) {
            MinioStorageService minio = minioStorageProvider.getIfAvailable();
            if (minio != null) {
                response.sendRedirect(minio.publicUrl(objectKey));
            }
            return;
        }
        FileStorageDedup meta = fileStorageDedupMapper.selectOne(
                new LambdaQueryWrapper<FileStorageDedup>().eq(FileStorageDedup::getObjectKey, objectKey));
        String ct = meta != null && meta.getContentType() != null && !meta.getContentType().isBlank()
                ? meta.getContentType()
                : "application/octet-stream";
        response.setContentType(ct);
        response.setHeader(HttpHeaders.ACCEPT_RANGES, "bytes");
        String fn = objectKey.contains("/") ? objectKey.substring(objectKey.lastIndexOf('/') + 1) : objectKey;
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION, "inline; filename*=UTF-8''" + URLEncoder.encode(fn, StandardCharsets.UTF_8));

        long fileLen = fileStorageService.localFileSize(objectKey);
        String range = request.getHeader(HttpHeaders.RANGE);
        if (range == null || range.isBlank() || !range.startsWith("bytes=")) {
            response.setStatus(HttpServletResponse.SC_OK);
            response.setContentLengthLong(fileLen);
            fileStorageService.streamLocalTo(objectKey, response.getOutputStream());
            return;
        }
        try {
            long[] se = parseSingleByteRange(range, fileLen);
            long start = se[0];
            long end = se[1];
            long contentLen = end - start + 1;
            response.setStatus(HttpServletResponse.SC_PARTIAL_CONTENT);
            response.setHeader(HttpHeaders.CONTENT_RANGE, "bytes " + start + "-" + end + "/" + fileLen);
            response.setContentLengthLong(contentLen);
            fileStorageService.streamLocalRange(objectKey, start, contentLen, response.getOutputStream());
        } catch (IllegalArgumentException ex) {
            response.setHeader(HttpHeaders.CONTENT_RANGE, "bytes */" + fileLen);
            response.sendError(HttpServletResponse.SC_REQUESTED_RANGE_NOT_SATISFIABLE);
        }
    }

    /** 仅处理单个区间（视频 seek 足够）；格式 bytes=start-end | bytes=start- | bytes=-suffix */
    private static long[] parseSingleByteRange(String rangeHeader, long fileSize) {
        if (fileSize <= 0) {
            throw new IllegalArgumentException("empty file");
        }
        String r = rangeHeader.substring("bytes=".length()).trim();
        int dash = r.indexOf('-');
        if (dash < 0) {
            throw new IllegalArgumentException("bad range");
        }
        String first = r.substring(0, dash);
        String second = r.substring(dash + 1);
        long start;
        long end;
        if (first.isEmpty()) {
            long suffixLen = Long.parseLong(second);
            if (suffixLen <= 0) {
                throw new IllegalArgumentException("suffix");
            }
            start = Math.max(0, fileSize - suffixLen);
            end = fileSize - 1;
        } else if (second.isEmpty()) {
            start = Long.parseLong(first);
            end = fileSize - 1;
        } else {
            start = Long.parseLong(first);
            end = Long.parseLong(second);
        }
        if (start < 0 || start >= fileSize || end < start) {
            throw new IllegalArgumentException("out of bounds");
        }
        end = Math.min(end, fileSize - 1);
        return new long[] {start, end};
    }

    private String buildPublicUrl(HttpServletRequest request, String objectKey) {
        if (!fileStorageService.isLocal()) {
            MinioStorageService minio = minioStorageProvider.getIfAvailable();
            return minio != null ? minio.publicUrl(objectKey) : "";
        }
        String base = request.getScheme() + "://" + request.getServerName() + ":" + request.getServerPort()
                + request.getContextPath();
        return base + "/api/files/public?k=" + URLEncoder.encode(objectKey, StandardCharsets.UTF_8);
    }
}

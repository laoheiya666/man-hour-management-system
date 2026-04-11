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
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartHttpServletRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.InputStream;
import java.math.BigInteger;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/files")
@RequiredArgsConstructor
public class FileController {

    private final FileStorageService fileStorageService;
    private final FileStorageDedupMapper fileStorageDedupMapper;
    private final ObjectProvider<MinioStorageService> minioStorageProvider;

    @PostMapping("/upload")
    public R<Map<String, Object>> upload(
            @RequestParam(value = "file", required = false) MultipartFile file,
            HttpServletRequest request
    ) throws Exception {
        CurrentUser.require();
        MultipartFile part = resolveUploadFile(file, request);
        if (part == null) {
            throw new BusinessException("请选择文件");
        }
        Path temp = Files.createTempFile("wh-up-", ".part");
        try {
            part.transferTo(temp);
            String hash = md5HexOfFile(temp);

            FileStorageDedup exist = fileStorageDedupMapper.selectById(hash);
            if (exist != null && exist.getObjectKey() != null
                    && !fileStorageService.storageObjectExists(exist.getObjectKey())) {
                log.warn("文件去重记录存在但存储中已无对象，将删除陈旧记录并重新上传: hash={} objectKey={}",
                        hash, exist.getObjectKey());
                fileStorageDedupMapper.deleteById(hash);
                exist = null;
            }
            String objectKey;
            if (exist != null) {
                objectKey = exist.getObjectKey();
            } else {
                String ext = "";
                String fn = part.getOriginalFilename();
                if (fn != null && fn.contains(".")) {
                    ext = fn.substring(fn.lastIndexOf('.'));
                }
                objectKey = fileStorageService.newObjectKey("uploads", ext);
                String ct = part.getContentType() != null && !part.getContentType().isBlank()
                        ? part.getContentType()
                        : "application/octet-stream";
                if (fileStorageService.isLocal()) {
                    fileStorageService.putLocalObjectFromTempFile(objectKey, temp);
                    temp = null;
                } else {
                    MinioStorageService minio = minioStorageProvider.getIfAvailable();
                    if (minio == null) {
                        throw new BusinessException("对象存储未就绪，无法上传");
                    }
                    try {
                        minio.putObjectFromFile(objectKey, temp, ct);
                    } catch (Exception ex) {
                        String m = ex.getMessage() != null ? ex.getMessage() : "";
                        if (m.contains("Failed to connect")
                                || m.contains("Connection refused")
                                || m.contains("ConnectException")) {
                            throw new BusinessException(
                                    "无法连接 MinIO，请确认：1）MinIO 已启动；2）app.minio.endpoint 为服务端本机地址（生产推荐 http://127.0.0.1:9000，不要用局域网 IP）；"
                                            + "3）浏览器访问走 Nginx 的 /api/ 代理，无需桶策略对公网开放读。");
                        }
                        throw ex;
                    }
                }
                FileStorageDedup d = new FileStorageDedup();
                d.setFileHash(hash);
                d.setObjectKey(objectKey);
                d.setContentType(ct);
                d.setCreatedAt(LocalDateTime.now());
                fileStorageDedupMapper.insert(d);
            }

            String url = buildPublicUrl(objectKey);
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

    /**
     * 解析上传文件：兼容字段名偏差；允许 0 字节但已命名文件（Spring 的 {@link MultipartFile#isEmpty()} 对 0 字节亦为 true）。
     */
    private static MultipartFile resolveUploadFile(MultipartFile file, HttpServletRequest request) {
        if (isPresentPart(file)) {
            return file;
        }
        if (request instanceof MultipartHttpServletRequest mreq) {
            for (MultipartFile f : mreq.getFileMap().values()) {
                if (isPresentPart(f)) {
                    return f;
                }
            }
        }
        return null;
    }

    private static boolean isPresentPart(MultipartFile f) {
        if (f == null) {
            return false;
        }
        if (!f.isEmpty()) {
            return true;
        }
        String n = f.getOriginalFilename();
        return n != null && !n.isBlank();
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
     * 本地模式：直接读磁盘；MinIO 模式：默认 302 到桶 URL（利于视频直链与 seek）。
     * 查询参数 {@code fn}=上传时的原始文件名（UTF-8）、{@code dl}=1 表示附件下载：将设置 Content-Disposition，
     * 且 MinIO 模式下改为经本机代理流出，以便浏览器保存为正确文件名。
     */
    @GetMapping("/public")
    public void publicFile(
            @RequestParam("k") String objectKey,
            @RequestParam(value = "fn", required = false) String downloadName,
            @RequestParam(value = "dl", required = false) String dl,
            HttpServletRequest request,
            HttpServletResponse response
    ) throws Exception {
        if (objectKey == null || objectKey.contains("..")) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }
        String safeSuggested = sanitizeDownloadFileName(downloadName);
        boolean asAttachment = "1".equals(dl) || "true".equalsIgnoreCase(dl);

        FileStorageDedup meta = fileStorageDedupMapper.selectOne(
                new LambdaQueryWrapper<FileStorageDedup>().eq(FileStorageDedup::getObjectKey, objectKey));
        String metaCt = meta != null && meta.getContentType() != null && !meta.getContentType().isBlank()
                ? meta.getContentType().trim()
                : "";
        String ct = effectiveContentType(objectKey, metaCt);

        String displayBase = (safeSuggested != null && !safeSuggested.isBlank())
                ? safeSuggested
                : (objectKey.contains("/") ? objectKey.substring(objectKey.lastIndexOf('/') + 1) : objectKey);
        String dispositionHeader = (asAttachment ? "attachment" : "inline")
                + "; filename*=UTF-8''"
                + URLEncoder.encode(displayBase, StandardCharsets.UTF_8);

        if (!fileStorageService.isLocal()) {
            MinioStorageService minio = minioStorageProvider.getIfAvailable();
            if (minio == null) {
                response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
                return;
            }
            long fileLen;
            try {
                fileLen = minio.statObject(objectKey).size();
            } catch (Exception ex) {
                if (isMinioObjectMissing(ex)) {
                    throw new BusinessException(
                            "文件在对象存储中不存在（可能桶被清空但数据库仍有去重记录）。请重新上传一次该文件，系统将自动补传。");
                }
                throw ex;
            }
            response.setContentType(ct);
            response.setHeader(HttpHeaders.ACCEPT_RANGES, "bytes");
            response.setHeader(HttpHeaders.CONTENT_DISPOSITION, dispositionHeader);
            String range = normalizeRangeHeader(request.getHeader(HttpHeaders.RANGE));
            if (range == null || range.isBlank() || !range.startsWith("bytes=")) {
                response.setStatus(HttpServletResponse.SC_OK);
                response.setContentLengthLong(fileLen);
                minio.streamObjectToOutputStream(objectKey, response.getOutputStream());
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
                minio.streamObjectRangeToOutputStream(objectKey, start, contentLen, response.getOutputStream());
            } catch (IllegalArgumentException ex) {
                response.setHeader(HttpHeaders.CONTENT_RANGE, "bytes */" + fileLen);
                response.sendError(HttpServletResponse.SC_REQUESTED_RANGE_NOT_SATISFIABLE);
            }
            return;
        }

        response.setContentType(ct);
        response.setHeader(HttpHeaders.ACCEPT_RANGES, "bytes");
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION, dispositionHeader);

        long fileLen = fileStorageService.localFileSize(objectKey);
        String range = normalizeRangeHeader(request.getHeader(HttpHeaders.RANGE));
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

    /**
     * 上传时 Multipart 常给出 {@code application/octet-stream}，浏览器对 {@code video} 用不明确 MIME 时可能无法解码。
     * 在元数据缺失或为通用流类型时按扩展名补全。
     */
    private static String effectiveContentType(String objectKey, String metaContentType) {
        if (metaContentType != null && !metaContentType.isBlank()
                && !"application/octet-stream".equalsIgnoreCase(metaContentType)) {
            return metaContentType;
        }
        int dot = objectKey.lastIndexOf('.');
        if (dot < 0 || dot >= objectKey.length() - 1) {
            return metaContentType != null && !metaContentType.isBlank()
                    ? metaContentType
                    : "application/octet-stream";
        }
        String ext = objectKey.substring(dot + 1).toLowerCase(Locale.ROOT);
        return switch (ext) {
            case "mp4", "m4v" -> "video/mp4";
            case "webm" -> "video/webm";
            case "ogg", "ogv" -> "video/ogg";
            case "mov" -> "video/quicktime";
            case "png" -> "image/png";
            case "jpg", "jpeg" -> "image/jpeg";
            case "gif" -> "image/gif";
            case "webp" -> "image/webp";
            case "svg" -> "image/svg+xml";
            case "pdf" -> "application/pdf";
            case "mp3" -> "audio/mpeg";
            case "wav" -> "audio/wav";
            default -> metaContentType != null && !metaContentType.isBlank()
                    ? metaContentType
                    : "application/octet-stream";
        };
    }

    /**
     * 仅实现单段 Range；若客户端发送多段（含逗号），改走整文件 200，避免解析错误导致播放失败。
     */
    private static String normalizeRangeHeader(String range) {
        if (range == null || range.isBlank()) {
            return range;
        }
        if (range.indexOf(',') >= 0) {
            return null;
        }
        return range;
    }

    private static boolean isMinioObjectMissing(Throwable ex) {
        String m = ex.getMessage() != null ? ex.getMessage() : "";
        return m.contains("does not exist") || m.contains("NoSuchKey") || m.contains("Not Found");
    }

    /** 仅保留安全的展示用文件名片段（路径去除、控制字符剔除）。 */
    private static String sanitizeDownloadFileName(String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.trim();
        if (s.isEmpty()) {
            return null;
        }
        s = s.replace('\\', '/');
        int p = s.lastIndexOf('/');
        if (p >= 0) {
            s = s.substring(p + 1).trim();
        }
        if (s.isEmpty() || ".".equals(s) || "..".equals(s)) {
            return null;
        }
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 32 && c != 127) {
                sb.append(c);
            }
        }
        s = sb.toString().trim();
        if (s.isEmpty()) {
            return null;
        }
        if (s.length() > 180) {
            s = s.substring(0, 180);
        }
        return s;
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

    /**
     * 本地存储：只返回相对路径，避免经反向代理/跨机访问时把 Host 拼成 127.0.0.1 导致其它设备无法加载附件。
     */
    private String buildPublicUrl(String objectKey) {
        return fileStorageService.publicUrl(objectKey);
    }
}

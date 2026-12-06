package com.yun.chatapp.file.service;

import com.yun.chatapp.common.hadndler.BusinessException;
import com.yun.chatapp.file.config.StorageConfigProperties;
import jakarta.annotation.PostConstruct;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

/**
 * 对象存储通用能力层：上传/读取文件。
 * 只负责"把文件存取好并返回相对路径 key"，不感知头像、聊天图片等具体业务。
 * 文件类型/大小白名单在这里统一把关，业务模块无需重复校验。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ObjectStorageService {

    /** 单文件大小上限：5MB（头像/图片消息场景足够） */
    public static final long MAX_FILE_SIZE = 5 * 1024 * 1024;

    /** 允许的图片媒体类型（浏览器上报的 jpeg 类型五花八门，统一归一化到 image/jpeg） */
    private static final String TYPE_JPEG = "image/jpeg";
    private static final String TYPE_PNG = "image/png";
    private static final String TYPE_WEBP = "image/webp";
    private static final String TYPE_GIF = "image/gif";

    private final S3Client s3Client;
    private final StorageConfigProperties storageConfig;

    /**
     * 上传文件到 bucket 的 dir/ 目录，返回对象 key（如 dir/uuid.png）。
     * 校验：非空、大小 ≤5MB、Content-Type + 文件魔数双重白名单。
     */
    public String upload(MultipartFile file, String dir) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "文件不能为空");
        }
        if (file.getSize() > MAX_FILE_SIZE) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "文件大小不能超过 5MB");
        }
        String contentType = normalizeContentType(file.getContentType());
        byte[] head = peek(file);
        if (!isAllowedImage(head, contentType)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "仅支持 jpg/png/webp/gif 图片");
        }
        return doUpload(file::getInputStream, file.getSize(), contentType, dir);
    }

    /**
     * 内部服务上传（跨服务 Feign 传输）：data 为完整文件字节，复用同一套校验与落库逻辑。
     */
    public String upload(byte[] data, String contentType, String dir) {
        if (data == null || data.length == 0) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "文件不能为空");
        }
        if (data.length > MAX_FILE_SIZE) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "文件大小不能超过 5MB");
        }
        String normalized = normalizeContentType(contentType);
        if (!isAllowedImage(data, normalized)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "仅支持 jpg/png/webp/gif 图片");
        }
        return doUpload(() -> new ByteArrayInputStream(data), data.length, normalized, dir);
    }

    private String doUpload(CheckedInputStreamSupplier supplier, long size,
                            String contentType, String dir) {
        String key = dir.replaceAll("/+$", "") + "/"
                + UUID.randomUUID().toString().replace("-", "")
                + extensionOf(contentType);

        PutObjectRequest putRequest = PutObjectRequest.builder()
                .bucket(storageConfig.getBucket())
                .key(key)
                .contentType(contentType)
                .build();
        try (InputStream in = supplier.get()) {
            s3Client.putObject(putRequest, RequestBody.fromInputStream(in, size));
        } catch (IOException e) {
            log.error("文件上传失败, key={}", key, e);
            throw new BusinessException(HttpStatus.INTERNAL_SERVER_ERROR, "文件读取失败", e);
        }
        return key;
    }

    /** 读取对象，返回可流式消费的输入流；key 不存在时底层抛 NoSuchKeyException */
    public ResponseInputStream<GetObjectResponse> get(String key) {
        if (key == null || key.isBlank()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "文件 key 不能为空");
        }
        return s3Client.getObject(GetObjectRequest.builder()
                .bucket(storageConfig.getBucket())
                .key(key)
                .build());
    }

    /** 读取文件头 12 字节，用于魔数识别 */
    private byte[] peek(MultipartFile file) {
        try (InputStream in = file.getInputStream()) {
            byte[] buf = new byte[12];
            int read = in.read(buf);
            byte[] head = new byte[Math.max(read, 0)];
            System.arraycopy(buf, 0, head, 0, head.length);
            return head;
        } catch (IOException e) {
            throw new BusinessException(HttpStatus.INTERNAL_SERVER_ERROR, "文件读取失败", e);
        }
    }

    private boolean isAllowedImage(byte[] head, String contentType) {
        return isPng(head) || isJpeg(head) || isGif(head) || isWebp(head)
                || TYPE_JPEG.equals(contentType)
                || TYPE_PNG.equals(contentType)
                || TYPE_WEBP.equals(contentType)
                || TYPE_GIF.equals(contentType);
    }

    private static boolean isPng(byte[] h) {
        return h.length >= 8 && (h[0] & 0xFF) == 0x89 && h[1] == 'P' && h[2] == 'N' && h[3] == 'G';
    }

    private static boolean isJpeg(byte[] h) {
        return h.length >= 3 && (h[0] & 0xFF) == 0xFF && (h[1] & 0xFF) == 0xD8 && (h[2] & 0xFF) == 0xFF;
    }

    private static boolean isGif(byte[] h) {
        return h.length >= 6 && h[0] == 'G' && h[1] == 'I' && h[2] == 'F' && h[3] == '8';
    }

    private static boolean isWebp(byte[] h) {
        return h.length >= 12 && h[0] == 'R' && h[1] == 'I' && h[2] == 'F' && h[3] == 'F'
                && h[8] == 'W' && h[9] == 'E' && h[10] == 'B' && h[11] == 'P';
    }

    /** 归一化浏览器上报的 Content-Type：null 兜底、image/jpg 等别名收敛 */
    private String normalizeContentType(String contentType) {
        if (contentType == null || contentType.isBlank()) {
            return "application/octet-stream";
        }
        return switch (contentType.toLowerCase()) {
            case "image/jpg", "image/pjpeg" -> TYPE_JPEG;
            default -> contentType.toLowerCase();
        };
    }

    private String extensionOf(String contentType) {
        return switch (contentType) {
            case TYPE_JPEG -> ".jpg";
            case TYPE_PNG -> ".png";
            case TYPE_WEBP -> ".webp";
            case TYPE_GIF -> ".gif";
            default -> "";
        };
    }

    @FunctionalInterface
    private interface CheckedInputStreamSupplier {
        InputStream get() throws IOException;
    }
}
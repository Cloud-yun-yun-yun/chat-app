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

    /** 允许的音频媒体类型：语音消息使用，覆盖 mp3/微信 aac/m4a/wav/amr/webm/ogg 常见录音格式 */
    private static final String TYPE_MP3 = "audio/mpeg";
    private static final String TYPE_M4A = "audio/mp4";
    private static final String TYPE_AAC = "audio/aac";
    private static final String TYPE_WAV = "audio/wav";
    private static final String TYPE_AMR = "audio/amr";
    private static final String TYPE_OGG = "audio/ogg";
    private static final String TYPE_WEBM_AUDIO = "audio/webm";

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
        if (!isAllowedImage(head, contentType) && !isAllowedAudio(head, contentType)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "仅支持图片(jpg/png/webp/gif)或音频(mp3/m4a/aac/wav/amr/webm/ogg)文件");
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
        if (!isAllowedImage(data, normalized) && !isAllowedAudio(data, normalized)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "仅支持图片(jpg/png/webp/gif)或音频(mp3/m4a/aac/wav/amr/webm/ogg)文件");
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

    /** 音频白名单：魔数命中 或 Content-Type 属于音频类型（两种来源任一命中即可） */
    private boolean isAllowedAudio(byte[] head, String contentType) {
        return isMp3(head) || isAac(head) || isM4a(head) || isWav(head)
                || isAmr(head) || isOgg(head) || isWebmAudio(head)
                || TYPE_MP3.equals(contentType)
                || TYPE_M4A.equals(contentType)
                || TYPE_AAC.equals(contentType)
                || TYPE_WAV.equals(contentType)
                || TYPE_AMR.equals(contentType)
                || TYPE_OGG.equals(contentType)
                || TYPE_WEBM_AUDIO.equals(contentType);
    }

    /** MP3：ID3 头 或 MPEG 帧同步字（0xFF Ex） */
    private static boolean isMp3(byte[] h) {
        return (h.length >= 3 && h[0] == 'I' && h[1] == 'D' && h[2] == '3')
                || (h.length >= 2 && (h[0] & 0xFF) == 0xFF && (h[1] & 0xE0) == 0xE0);
    }

    /** AAC 原始流：ADTS 帧同步（0xFF F1/...） */
    private static boolean isAac(byte[] h) {
        return h.length >= 2 && (h[0] & 0xFF) == 0xFF && (h[1] & 0xF6) == 0xF0;
    }

    /** MP4/M4A：第 5~8 字节为 ftyp box 标识 */
    private static boolean isM4a(byte[] h) {
        return h.length >= 8 && h[4] == 'f' && h[5] == 't' && h[6] == 'y' && h[7] == 'p';
    }

    /** WAV：RIFF....WAVE */
    private static boolean isWav(byte[] h) {
        return h.length >= 12 && h[0] == 'R' && h[1] == 'I' && h[2] == 'F' && h[3] == 'F'
                && h[8] == 'W' && h[9] == 'A' && h[10] == 'V' && h[11] == 'E';
    }

    /** AMR：'#!AMR' 文件头 */
    private static boolean isAmr(byte[] h) {
        return h.length >= 6 && h[0] == '#' && h[1] == '!' && h[2] == 'A'
                && h[3] == 'M' && h[4] == 'R';
    }

    /** OGG：OggS 同步标识 */
    private static boolean isOgg(byte[] h) {
        return h.length >= 4 && h[0] == 'O' && h[1] == 'g' && h[2] == 'g' && h[3] == 'S';
    }

    /** WebM 容器音频（Opus/Vorbis）：EBML 头 1A 45 DF A3 */
    private static boolean isWebmAudio(byte[] h) {
        return h.length >= 4 && (h[0] & 0xFF) == 0x1A && (h[1] & 0xFF) == 0x45
                && (h[2] & 0xFF) == 0xDF && (h[3] & 0xFF) == 0xA3;
    }

    /** 归一化浏览器上报的 Content-Type：null 兜底、image/jpg 等别名收敛 */
    private String normalizeContentType(String contentType) {
        if (contentType == null || contentType.isBlank()) {
            return "application/octet-stream";
        }
        String lower = contentType.toLowerCase();
        return switch (lower) {
            case "image/jpg", "image/pjpeg" -> TYPE_JPEG;
            case "audio/x-m4a", "audio/m4a", "audio/x-mp4" -> TYPE_M4A;
            case "audio/x-wav", "audio/wave", "audio/x-pn-wav" -> TYPE_WAV;
            case "audio/mp3", "audio/x-mp3", "audio/mpeg3", "audio/x-mpeg-3" -> TYPE_MP3;
            case "audio/x-amr", "audio/amr-wb" -> TYPE_AMR;
            default -> lower;
        };
    }

    private String extensionOf(String contentType) {
        return switch (contentType) {
            case TYPE_JPEG -> ".jpg";
            case TYPE_PNG -> ".png";
            case TYPE_WEBP -> ".webp";
            case TYPE_GIF -> ".gif";
            case TYPE_MP3 -> ".mp3";
            case TYPE_M4A -> ".m4a";
            case TYPE_AAC -> ".aac";
            case TYPE_WAV -> ".wav";
            case TYPE_AMR -> ".amr";
            case TYPE_OGG -> ".ogg";
            case TYPE_WEBM_AUDIO -> ".webm";
            default -> "";
        };
    }

    @FunctionalInterface
    private interface CheckedInputStreamSupplier {
        InputStream get() throws IOException;
    }
}
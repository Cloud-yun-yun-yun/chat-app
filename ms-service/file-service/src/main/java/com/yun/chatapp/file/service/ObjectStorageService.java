package com.yun.chatapp.file.service;

import com.yun.chatapp.common.hadndler.BusinessException;
import com.yun.chatapp.file.config.StorageConfigProperties;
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

    /** 单文件大小上限：头像/图片/语音等媒体场景足够 */
    public static final long MAX_FILE_SIZE = 5 * 1024 * 1024;

    /** 单文件大小上限：普通文件（文档/表格/压缩包等消息附件） */
    public static final long MAX_FILE_SIZE_FILE = 100 * 1024 * 1024;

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

    /** 允许的普通文件媒体类型：文件消息使用，覆盖常用文档/压缩包格式 */
    private static final String TYPE_PDF = "application/pdf";
    private static final String TYPE_DOC = "application/msword";
    private static final String TYPE_DOCX = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
    private static final String TYPE_XLS = "application/vnd.ms-excel";
    private static final String TYPE_XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    private static final String TYPE_PPT = "application/vnd.ms-powerpoint";
    private static final String TYPE_PPTX = "application/vnd.openxmlformats-officedocument.presentationml.presentation";
    private static final String TYPE_TXT = "text/plain";
    private static final String TYPE_ZIP = "application/zip";
    private static final String TYPE_RAR = "application/vnd.rar";
    private static final String TYPE_7Z = "application/x-7z-compressed";

    private final S3Client s3Client;
    private final StorageConfigProperties storageConfig;

    /**
     * 上传文件到 bucket 的 dir/ 目录，返回对象 key（如 dir/uuid.pdf）。
     * 校验：非空、大小按类别限额（图片/音频 ≤5MB，普通文件 ≤100MB）、
     * Content-Type + 文件魔数双重白名单，另加空壳文件防御。
     */
    public String upload(MultipartFile file, String dir) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "文件不能为空");
        }

        String contentType = normalizeContentType(file.getContentType());
        byte[] head = peek(file);
        // 空壳防御：文件头读不任何有效字节（全 0），视为损坏/模拟文件，魔数与
        // Content-Type 白名单都无法兜底，直接拒绝入库，避免"大小正常、内容全 0"的对象污染存储
        if (isBlankContent(head)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "文件内容无效（空壳文件），请重新选择文件");
        }
        if (isAllowedImage(head, contentType) || isAllowedAudio(head, contentType)) {
            if (file.getSize() > MAX_FILE_SIZE) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "文件大小不能超过 5MB");
            }
        } else if (isAllowedFile(head, contentType)) {
            if (file.getSize() > MAX_FILE_SIZE_FILE) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "文件大小不能超过 100MB");
            }
        } else {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "仅支持图片(jpg/png/webp/gif)、音频(mp3/m4a/aac/wav/amr/webm/ogg)或"
                            + "文件(pdf/doc/docx/xls/xlsx/ppt/pptx/txt/zip/rar/7z)文件");
        }
        return doUpload(file::getInputStream, file.getSize(), contentType, head, dir);
    }

    /**
     * 内部服务上传（跨服务 Feign 传输）：data 为完整文件字节，复用同一套校验与落库逻辑。
     */
    public String upload(byte[] data, String contentType, String dir) {
        if (data == null || data.length == 0) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "文件不能为空");
        }

        String normalized = normalizeContentType(contentType);
        byte[] head = peek(data);
        if (isBlankContent(head)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "文件内容无效（空壳文件），请重新选择文件");
        }
        if (isAllowedImage(head, normalized) || isAllowedAudio(head, normalized)) {
            if (data.length > MAX_FILE_SIZE) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "文件大小不能超过 5MB");
            }
        } else if (isAllowedFile(head, normalized)) {
            if (data.length > MAX_FILE_SIZE_FILE) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "文件大小不能超过 100MB");
            }
        } else {
            throw new BusinessException(HttpStatus.BAD_REQUEST,
                    "仅支持图片(jpg/png/webp/gif)、音频(mp3/m4a/aac/wav/amr/webm/ogg)或"
                            + "文件(pdf/doc/docx/xls/xlsx/ppt/pptx/txt/zip/rar/7z)文件");
        }
        return doUpload(() -> new ByteArrayInputStream(data), data.length, normalized, head, dir);
    }

    private String doUpload(CheckedInputStreamSupplier supplier, long size, String contentType,
                            byte[] head, String dir) {
        String key = dir.replaceAll("/+$", "") + "/"
                + UUID.randomUUID().toString().replace("-", "")
                + extensionOf(contentType, head);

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

    /** 取字节数组头部 12 字节，用于魔数识别 */
    private byte[] peek(byte[] data) {
        byte[] head = new byte[Math.min(12, data.length)];
        System.arraycopy(data, 0, head, 0, head.length);
        return head;
    }

    /** 空壳判定：读到的头部字节全部为 0（或被截断到 0 字节） */
    private boolean isBlankContent(byte[] head) {
        if (head == null || head.length == 0) {
            return true;
        }
        for (byte b : head) {
            if (b != 0) {
                return false;
            }
        }
        return true;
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

    /** 文件白名单：魔数命中 或 Content-Type 属于文档/压缩包类型。docx/xlsx/pptx 与 zip 同为 PK 容器，
     * 仅凭魔数无法细分，故以魔数识别大类、Content-Type 细分小类，两种来源任一命中即可。 */
    private boolean isAllowedFile(byte[] head, String contentType) {
        return isPdf(head) || isZipContainer(head) || isOle2(head) || is7z(head) || isRar(head)
                || TYPE_PDF.equals(contentType)
                || TYPE_DOC.equals(contentType)
                || TYPE_DOCX.equals(contentType)
                || TYPE_XLS.equals(contentType)
                || TYPE_XLSX.equals(contentType)
                || TYPE_PPT.equals(contentType)
                || TYPE_PPTX.equals(contentType)
                || TYPE_TXT.equals(contentType)
                || TYPE_ZIP.equals(contentType)
                || TYPE_RAR.equals(contentType)
                || TYPE_7Z.equals(contentType);
    }

    /** PDF：%PDF- */
    private static boolean isPdf(byte[] h) {
        return h.length >= 5 && h[0] == '%' && h[1] == 'P' && h[2] == 'D' && h[3] == 'F' && h[4] == '-';
    }

    /** ZIP 容器：PK\x03\x04（标准 zip/docx/xlsx/pptx 均由 PK 头开始） */
    private static boolean isZipContainer(byte[] h) {
        return h.length >= 4 && h[0] == 'P' && h[1] == 'K' && h[2] == 0x03 && h[3] == 0x04;
    }

    /** OLE2 复合文档（旧版 doc/xls/ppt）：D0 CF 11 E0 A1 B1 1A E1 */
    private static boolean isOle2(byte[] h) {
        return h.length >= 8 && (h[0] & 0xFF) == 0xD0 && (h[1] & 0xFF) == 0xCF
                && (h[2] & 0xFF) == 0x11 && (h[3] & 0xFF) == 0xE0
                && (h[4] & 0xFF) == 0xA1 && (h[5] & 0xFF) == 0xB1
                && (h[6] & 0xFF) == 0x1A && (h[7] & 0xFF) == 0xE1;
    }

    /** 7z：37 7A BC AF 27 1C */
    private static boolean is7z(byte[] h) {
        return h.length >= 6 && (h[0] & 0xFF) == 0x37 && (h[1] & 0xFF) == 0x7A
                && (h[2] & 0xFF) == 0xBC && (h[3] & 0xFF) == 0xAF
                && (h[4] & 0xFF) == 0x27 && (h[5] & 0xFF) == 0x1C;
    }

    /** RAR：Rar!\x1A\x07（兼容 1.5 与 5.x 签名） */
    private static boolean isRar(byte[] h) {
        return h.length >= 7 && h[0] == 'R' && h[1] == 'a' && h[2] == 'r' && h[3] == '!'
                && (h[4] & 0xFF) == 0x1A && (h[5] & 0xFF) == 0x07;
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
            case "application/x-pdf", "application/acrobat" -> TYPE_PDF;
            case "application/x-zip-compressed", "application/x-zip", "application/octet-stream-zip" -> TYPE_ZIP;
            case "application/x-rar-compressed" -> TYPE_RAR;
            default -> lower;
        };
    }

    /** 按 Content-Type 返回扩展名；未知类型时按魔数兜底补扩展名，识别不出返回空串（key 无后缀也可正常存取） */
    private String extensionOf(String contentType, byte[] head) {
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
            case TYPE_PDF -> ".pdf";
            case TYPE_DOC -> ".doc";
            case TYPE_DOCX -> ".docx";
            case TYPE_XLS -> ".xls";
            case TYPE_XLSX -> ".xlsx";
            case TYPE_PPT -> ".ppt";
            case TYPE_PPTX -> ".pptx";
            case TYPE_TXT -> ".txt";
            case TYPE_ZIP -> ".zip";
            case TYPE_RAR -> ".rar";
            case TYPE_7Z -> ".7z";
            // 浏览器 Content-Type 与已知类型对不上时，按魔数兜底补上真实扩展名，
            // 避免生成无后缀 key，导致下载/打开时系统无法按扩展名匹配应用
            default -> {
                if (isPdf(head)) {
                    yield ".pdf";
                }
                if (isZipContainer(head)) {
                    yield ".zip";
                }
                if (isOle2(head)) {
                    yield ".doc";
                }
                if (is7z(head)) {
                    yield ".7z";
                }
                if (isRar(head)) {
                    yield ".rar";
                }
                if (isJpeg(head)) {
                    yield ".jpg";
                }
                if (isPng(head)) {
                    yield ".png";
                }
                if (isGif(head)) {
                    yield ".gif";
                }
                if (isWebp(head)) {
                    yield ".webp";
                }
                if (isMp3(head)) {
                    yield ".mp3";
                }
                if (isM4a(head)) {
                    yield ".m4a";
                }
                if (isAac(head)) {
                    yield ".aac";
                }
                if (isWav(head)) {
                    yield ".wav";
                }
                if (isAmr(head)) {
                    yield ".amr";
                }
                if (isOgg(head)) {
                    yield ".ogg";
                }
                if (isWebmAudio(head)) {
                    yield ".webm";
                }
                yield "";
            }
        };
    }

    @FunctionalInterface
    private interface CheckedInputStreamSupplier {
        InputStream get() throws IOException;
    }
}
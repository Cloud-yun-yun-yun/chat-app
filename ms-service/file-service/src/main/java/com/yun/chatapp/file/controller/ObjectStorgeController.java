package com.yun.chatapp.file.controller;

import com.yun.chatapp.common.model.InternalUploadRequest;
import com.yun.chatapp.common.model.Result;
import com.yun.chatapp.common.model.UploadVO;
import com.yun.chatapp.file.service.ObjectStorageService;
import java.io.InputStream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;

/**
 * 对象存储模块对外能力（通用上传 + 同源回显），不绑定任何业务。
 */

@Slf4j
@RestController
@RequiredArgsConstructor
public class ObjectStorgeController {

    private final ObjectStorageService objectStorageService;

    /**
     * 通用文件上传：存入 bucket 的 dir/ 目录，返回 {key, url}。
     * url 为浏览器同源回显路径 /files/{key}，不依赖公网地址/IP 即可展示。
     */
    @PostMapping("/api/upload")
    public Result<UploadVO> upload(@RequestParam(value = "dir", defaultValue = "files") String dir,
                                   @RequestParam("file") MultipartFile file) {
        String key = objectStorageService.upload(file, dir);
        return Result.success(UploadVO.of(key, "/files/" + key));
    }

    /**
     * 内部服务专用上传：语义与 /api/upload 完全一致，仅用于被其他微服务通过 Feign 调用
     * （如头像上传由 user-service 转发到本服务，避免业务模块重复引入对象存储 SDK）。
     * 跨服务采用 base64 JSON 传输，避免引入 Feign multipart 额外依赖。
     */
    @PostMapping("/api/upload/internal")
    public Result<UploadVO> uploadInternal(@RequestBody InternalUploadRequest request) {
        byte[] data = request.decodeData();
        String key = objectStorageService.upload(data, request.getContentType(), request.getDir());
        return Result.success(UploadVO.of(key, "/files/" + key));
    }

    /**
     * 文件回显：浏览器同源访问 /files/{key}，后端从对象存储拉流并设置正确 Content-Type。
     * 这个路径要放进鉴权拦截器的白名单，因为 <img> 请求不会携带 Authorization 头。
     */
    @GetMapping("/files/{*key}")
    public ResponseEntity<StreamingResponseBody> getFile(@PathVariable String key) {
        try {
            ResponseInputStream<GetObjectResponse> response = objectStorageService.get(key);
            MediaType mediaType = toMediaType(response.response().contentType());
            return ResponseEntity.ok()
                    .contentType(mediaType)
                    .header("Content-Disposition", "inline")
                    .body(output -> {
                        try (InputStream in = response) {
                            in.transferTo(output);
                        } catch (Exception e) {
                            log.warn("回显文件失败, key={}", key, e);
                        }
                    });
        } catch (NoSuchKeyException e) {
            log.warn("文件不存在, key={}", key);
            return ResponseEntity.notFound().build();
        }
    }

    private MediaType toMediaType(String contentType) {
        if (contentType != null) {
            try {
                return MediaType.parseMediaType(contentType);
            } catch (Exception e) {
                log.warn("无法解析的 Content-Type: {}", contentType);
            }
        }
        return MediaType.APPLICATION_OCTET_STREAM;
    }
}
package com.yun.chatapp.modules.objectStorge;

import com.yun.chatapp.common.model.Result;
import com.yun.chatapp.modules.objectStorge.model.UploadVO;
import com.yun.chatapp.modules.objectStorge.service.ObjectStorageService;
import java.io.InputStream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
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
     * 例：curl -F "file=@a.png" -F "dir=files" http://localhost:8081/api/upload （需带登录 token）
     */
    @PostMapping("/api/upload")
    public Result<UploadVO> upload(@RequestParam(value = "dir", defaultValue = "files") String dir,
                                   @RequestParam("file") MultipartFile file) {
        String key = objectStorageService.upload(file, dir);
        return Result.success(new UploadVO(key, "/files/" + key));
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
package com.yun.chatapp.user.feign;

import com.yun.chatapp.common.model.InternalUploadRequest;
import com.yun.chatapp.common.model.Result;
import com.yun.chatapp.common.model.UploadVO;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

/**
 * file-service 内部接口客户端：
 * 头像上传时把文件字节经 base64 JSON 转发给对象存储服务，业务模块无需引入 S3 SDK。
 */
@FeignClient(name = "file-service")
public interface FileServiceClient {

    @PostMapping("/api/upload/internal")
    Result<UploadVO> uploadInternal(@RequestBody InternalUploadRequest request);
}
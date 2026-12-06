package com.yun.chatapp.common.model;

import java.io.Serializable;
import java.util.Base64;
import lombok.Data;

/**
 * 内部服务上传请求：跨服务经 Feign 以 base64 JSON 传输文件字节，
 * 与字节流本身保持同样的业务语义，避免引入 Feign multipart 依赖。
 */
@Data
public class InternalUploadRequest implements Serializable {

    /** 存储目录，如 avatar/123 */
    private String dir;

    /** 原始文件 Content-Type */
    private String contentType;

    /** base64 编码的文件字节 */
    private String data;

    public byte[] decodeData() {
        if (data == null) {
            return new byte[0];
        }
        return Base64.getDecoder().decode(data);
    }
}
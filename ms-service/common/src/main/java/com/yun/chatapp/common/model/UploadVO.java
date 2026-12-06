package com.yun.chatapp.common.model;

import java.io.Serializable;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 通用上传结果：key 为对象存储中的相对路径，url 为浏览器同源可访问的回显路径。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class UploadVO implements Serializable {
    private String key;
    private String url;

    public static UploadVO of(String key, String url) {
        return new UploadVO(key, url);
    }
}
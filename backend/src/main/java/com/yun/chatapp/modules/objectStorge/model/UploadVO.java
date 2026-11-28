package com.yun.chatapp.modules.objectStorge.model;

/**
 * 通用上传结果：key 为对象存储中的相对路径，url 为浏览器同源可访问的回显路径。
 */
public record UploadVO(String key, String url) {
}
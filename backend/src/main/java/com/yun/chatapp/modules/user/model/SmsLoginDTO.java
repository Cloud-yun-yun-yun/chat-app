package com.yun.chatapp.modules.user.model;

import lombok.Builder;

@Builder
public record SmsLoginDTO(String phone, String code) {
}
package com.yun.collab.modules.user.model;

import lombok.Builder;

@Builder
public record SmsLoginDTO(String phone, String code) {
}
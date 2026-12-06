package com.yun.chatapp.user.model;

import java.io.Serializable;
import lombok.Builder;

@Builder
public record SmsLoginDTO(String phone, String code) implements Serializable {
}
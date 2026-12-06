package com.yun.chatapp.user.model;

import java.io.Serializable;
import lombok.Builder;

@Builder
public record SmsCodeDTO(String phone) implements Serializable {
}
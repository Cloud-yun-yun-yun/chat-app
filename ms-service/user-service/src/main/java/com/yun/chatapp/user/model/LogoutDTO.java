package com.yun.chatapp.user.model;

import java.io.Serializable;
import lombok.Builder;

@Builder
public record LogoutDTO(String token) implements Serializable {
}
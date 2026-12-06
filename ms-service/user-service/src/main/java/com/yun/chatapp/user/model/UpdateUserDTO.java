package com.yun.chatapp.user.model;

import java.io.Serializable;
import lombok.Builder;

@Builder
public record UpdateUserDTO(String avatar, String nickname, String phone) implements Serializable {
}
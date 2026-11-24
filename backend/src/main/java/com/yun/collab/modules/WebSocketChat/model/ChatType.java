package com.yun.collab.modules.WebSocketChat.model;

/**
 * WebSocket 会话类型
 */
public enum ChatType {

    /** 群聊 */
    GROUP("GROUP", "群聊"),

    /** 个人（私聊） */
    USER("USER", "个人"),

    /** 通知（仅服务端推送，如好友申请提醒） */
    NOTICE("NOTICE", "通知");

    private final String code;

    private final String desc;

    ChatType(String code, String desc) {
        this.code = code;
        this.desc = desc;
    }

    public String code() {
        return code;
    }

    public String desc() {
        return desc;
    }

    public static ChatType from(String code) {
        if (code == null) {
            return null;
        }
        for (ChatType type : values()) {
            if (type.code.equals(code)) {
                return type;
            }
        }
        return null;
    }
}
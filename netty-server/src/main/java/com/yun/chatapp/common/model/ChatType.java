package com.yun.chatapp.common.model;

/** WebSocket 会话类型：两版同构，共用一份。 */
public enum ChatType {

    GROUP("GROUP", "群聊"),
    USER("USER", "个人"),
    NOTICE("NOTICE", "通知");

    private final String code;
    private final String desc;

    ChatType(String code, String desc) {
        this.code = code;
        this.desc = desc;
    }

    public String code() { return code; }

    public String desc() { return desc; }

    public static ChatType from(String code) {
        if (code == null) return null;
        for (ChatType type : values()) {
            if (type.code.equals(code)) return type;
        }
        return null;
    }
}

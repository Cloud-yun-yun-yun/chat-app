CREATE TABLE group_info (
    id BIGSERIAL PRIMARY KEY,
    group_name VARCHAR(100) NOT NULL,
    group_owner BIGINT NOT NULL,
    invite_code VARCHAR(8) NOT NULL UNIQUE,
    create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE group_member (
    id BIGSERIAL PRIMARY KEY,
    group_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    group_nickname VARCHAR(50),
    join_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (group_id, user_id)
);

CREATE TABLE group_message (
    id BIGSERIAL PRIMARY KEY,
    group_id BIGINT NOT NULL,
    sender_id BIGINT NOT NULL,
    sender_name VARCHAR(50),
    content TEXT,
    msg_type VARCHAR(16) NOT NULL DEFAULT 'TEXT',
    audio VARCHAR(255),
    audio_duration INT,
    image VARCHAR(255),
    file_name VARCHAR(255),
    file VARCHAR(255),
    file_size BIGINT,
    seq_no BIGINT NOT NULL DEFAULT 0,
    read_count BIGINT NOT NULL DEFAULT 0,
    create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_group_message_group_time ON group_message (group_id, create_time);

-- 存量库升级：群成员表增加群昵称字段（新库建表已包含）
ALTER TABLE group_member ADD COLUMN IF NOT EXISTS group_nickname VARCHAR(50);

-- 存量库升级：群消息表增加会话内序列号字段（新库建表已包含）
ALTER TABLE group_message ADD COLUMN IF NOT EXISTS seq_no BIGINT NOT NULL DEFAULT 0;

-- 存量库升级：群消息表增加已读数量字段（新库建表已包含）
ALTER TABLE group_message ADD COLUMN IF NOT EXISTS read_count BIGINT NOT NULL DEFAULT 0;

-- 存量库升级：群消息表增加消息类型、语音文件与语音时长字段（TEXT=文本 AUDIO=语音，新库建表已包含）
ALTER TABLE group_message ADD COLUMN IF NOT EXISTS msg_type VARCHAR(16) NOT NULL DEFAULT 'TEXT';
ALTER TABLE group_message ADD COLUMN IF NOT EXISTS audio VARCHAR(255);
ALTER TABLE group_message ADD COLUMN IF NOT EXISTS audio_duration INT;

-- 存量库升级：群消息表增加图片与文件字段（IMAGE=图片 FILE=文件，新库建表已包含）
ALTER TABLE group_message ADD COLUMN IF NOT EXISTS image VARCHAR(255);
ALTER TABLE group_message ADD COLUMN IF NOT EXISTS file_name VARCHAR(255);
ALTER TABLE group_message ADD COLUMN IF NOT EXISTS file VARCHAR(255);
ALTER TABLE group_message ADD COLUMN IF NOT EXISTS file_size BIGINT;
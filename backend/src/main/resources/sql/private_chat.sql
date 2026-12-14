-- 私聊消息表：status PENDING=处理中 DELIVERED=已送达 READED=已读（默认值由实体类控制，数据库不设默认）
-- relation_key 会话关系键：LEAST(发送方,接收方):GREATEST(发送方,接收方)，正反方向算出的值相同
CREATE TABLE private_message (
    id BIGSERIAL PRIMARY KEY,
    from_user_id BIGINT NOT NULL,
    from_name VARCHAR(50),
    to_user_id BIGINT NOT NULL,
    content TEXT,
    msg_type VARCHAR(16) NOT NULL DEFAULT 'TEXT',
    audio VARCHAR(255),
    audio_duration INT,
    image VARCHAR(255),
    file_name VARCHAR(255),
    file VARCHAR(255),
    file_size BIGINT,
    status VARCHAR(16) NOT NULL,
    relation_key VARCHAR(32),
    seq_no BIGINT NOT NULL DEFAULT 0,
    create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_private_message_pair_time ON private_message (from_user_id, to_user_id, create_time);
CREATE INDEX idx_private_message_relation_time ON private_message (relation_key, create_time);

-- 好友关系表：单向一条记录，加好友时同时写入正反两条，便于查询"我的好友"
CREATE TABLE friend (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    friend_id BIGINT NOT NULL,
    create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (user_id, friend_id)
);
CREATE INDEX idx_friend_user ON friend (user_id);

-- 好友申请表：status 0=待处理 1=已同意 2=已拒绝
-- to_user_read 接收者是否已读（0=未读 1=已读），供接收者申请列表展示未读标记
CREATE TABLE friend_request (
    id BIGSERIAL PRIMARY KEY,
    from_user_id BIGINT NOT NULL,
    from_name VARCHAR(50),
    to_user_id BIGINT NOT NULL,
    message VARCHAR(200),
    status SMALLINT NOT NULL DEFAULT 0,
    to_user_read SMALLINT NOT NULL DEFAULT 0,
    create_time TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    handle_time TIMESTAMP
);
CREATE INDEX idx_friend_request_to ON friend_request (to_user_id, status);

-- 存量库升级：私聊消息表增加会话内序列号字段（新库建表已包含）
ALTER TABLE private_message ADD COLUMN IF NOT EXISTS seq_no BIGINT NOT NULL DEFAULT 0;

-- 存量库升级：私聊消息表增加消息类型、语音文件与语音时长字段（TEXT=文本 AUDIO=语音，新库建表已包含）
ALTER TABLE private_message ADD COLUMN IF NOT EXISTS msg_type VARCHAR(16) NOT NULL DEFAULT 'TEXT';
ALTER TABLE private_message ADD COLUMN IF NOT EXISTS audio VARCHAR(255);
ALTER TABLE private_message ADD COLUMN IF NOT EXISTS audio_duration INT;

-- 存量库升级：私聊消息表增加图片与文件字段（IMAGE=图片 FILE=文件，新库建表已包含）
ALTER TABLE private_message ADD COLUMN IF NOT EXISTS image VARCHAR(255);
ALTER TABLE private_message ADD COLUMN IF NOT EXISTS file_name VARCHAR(255);
ALTER TABLE private_message ADD COLUMN IF NOT EXISTS file VARCHAR(255);
ALTER TABLE private_message ADD COLUMN IF NOT EXISTS file_size BIGINT;

-- 存量库升级：好友申请表增加接收者已读字段（0=未读 1=已读，新库建表已包含）
ALTER TABLE friend_request ADD COLUMN IF NOT EXISTS to_user_read SMALLINT NOT NULL DEFAULT 0;
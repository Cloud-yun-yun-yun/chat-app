-- 存量库增量升级：私聊/群聊消息表新增图片与文件字段
-- msg_type 取值扩展：TEXT=文本 AUDIO=语音 IMAGE=图片 FILE=文件
-- image   = 图片对象存储 key，前端经 /files/{key} 回显
-- file    = 文件对象存储 key，前端经 /files/{key} 作为下载/预览路径
-- file_name = 文件展示名（下载时用），file_size = 文件大小（字节）
-- 全部使用 ADD COLUMN IF NOT EXISTS，可重复执行、不影响新库

-- 私聊消息表
ALTER TABLE private_message ADD COLUMN IF NOT EXISTS image VARCHAR(255);
ALTER TABLE private_message ADD COLUMN IF NOT EXISTS file_name VARCHAR(255);
ALTER TABLE private_message ADD COLUMN IF NOT EXISTS file VARCHAR(255);
ALTER TABLE private_message ADD COLUMN IF NOT EXISTS file_size BIGINT;

-- 群聊消息表
ALTER TABLE group_message ADD COLUMN IF NOT EXISTS image VARCHAR(255);
ALTER TABLE group_message ADD COLUMN IF NOT EXISTS file_name VARCHAR(255);
ALTER TABLE group_message ADD COLUMN IF NOT EXISTS file VARCHAR(255);
ALTER TABLE group_message ADD COLUMN IF NOT EXISTS file_size BIGINT;
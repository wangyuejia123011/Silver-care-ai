-- 银龄智护：家属看板「今日生活状态 + 亲情留言」升级脚本
-- 幂等，可重复执行。执行顺序：先跑本脚本，再部署后端，最后重编译前端。
-- 适用库：微信云托管 elderly_ai / 本地测试库均可。

CREATE TABLE IF NOT EXISTS daily_life_status (
    id            BIGINT       PRIMARY KEY AUTO_INCREMENT COMMENT '主键ID',
    user_id       BIGINT       NOT NULL COMMENT '关联老人用户ID',
    status_date   DATE         NOT NULL COMMENT '状态日期',
    steps         INT          DEFAULT NULL COMMENT '当日步数',
    steps_source  VARCHAR(20)  DEFAULT '' COMMENT '步数来源：werun=微信运动 / estimate=家属估测 / manual=手工填写',
    mood          VARCHAR(20)  DEFAULT '' COMMENT '心情：happy=开心 / ok=一般 / down=低落',
    mood_source   VARCHAR(20)  DEFAULT '' COMMENT '心情来源：elder / family',
    health        VARCHAR(20)  DEFAULT '' COMMENT '健康自报：good=精神好 / sick=不舒服 / doctor=需就医',
    health_source VARCHAR(20)  DEFAULT '' COMMENT '健康来源：elder / family',
    remark        VARCHAR(200) DEFAULT '' COMMENT '备注',
    create_time   DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time   DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    UNIQUE KEY uk_user_date (user_id, status_date),
    INDEX idx_status_date (status_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='老人每日生活状态表（步数/心情/健康）';

CREATE TABLE IF NOT EXISTS family_message (
    id              BIGINT       PRIMARY KEY AUTO_INCREMENT COMMENT '主键ID',
    bind_id         BIGINT       NOT NULL COMMENT '关联 family_bind.id，限定只看当前绑定',
    elderly_user_id BIGINT       NOT NULL COMMENT '关联老人用户ID',
    sender_open_id  VARCHAR(64)  DEFAULT '' COMMENT '发送人微信openId',
    sender_name     VARCHAR(50)  DEFAULT '' COMMENT '发送人称呼（如 儿子）',
    content         VARCHAR(500) NOT NULL DEFAULT '' COMMENT '文字内容或语音转写',
    msg_type        VARCHAR(20)  DEFAULT 'text' COMMENT '消息类型：text / voice',
    audio_url       VARCHAR(255) DEFAULT '' COMMENT '语音文件地址（预留）',
    read_status     TINYINT      DEFAULT 0 COMMENT '老人是否已读/已听：0-否 1-是',
    create_time     DATETIME     DEFAULT CURRENT_TIMESTAMP COMMENT '发送时间',
    INDEX idx_bind_time (bind_id, create_time),
    INDEX idx_elderly (elderly_user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='子女给老人的留言表';

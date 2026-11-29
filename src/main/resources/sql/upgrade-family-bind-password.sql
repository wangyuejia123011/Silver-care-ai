-- ============================================================
-- 家属端入口密码：给 family_bind 增加 password 列
-- 老人端「我的」页家属入口需验证此密码才能切换成家属身份
-- 幂等：重复执行安全（MySQL 不支持 ADD COLUMN IF NOT EXISTS，用存储过程判断）
-- 部署顺序：先跑本脚本 → 再重新部署后端
-- ============================================================
DROP PROCEDURE IF EXISTS add_family_bind_password;
DELIMITER $$
CREATE PROCEDURE add_family_bind_password()
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'family_bind'
          AND COLUMN_NAME = 'password'
    ) THEN
        ALTER TABLE family_bind
            ADD COLUMN password VARCHAR(64) NULL COMMENT '家属端入口密码SHA-256哈希，护工为NULL'
            AFTER notify_enabled;
    END IF;
END$$
DELIMITER ;
CALL add_family_bind_password();
DROP PROCEDURE IF EXISTS add_family_bind_password;

-- 说明：password 留空表示该家属尚未设置密码，前端首次进入会引导设置。
-- 演示种子家属（demo_family_001/002）同样需要先设置一次密码。

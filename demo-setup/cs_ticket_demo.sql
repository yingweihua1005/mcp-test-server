-- =============================================================================
-- 工单演示数据（可选）—— 让 get_ticket / list_tickets 在干净环境开箱可演示
-- =============================================================================
-- 为什么是独立脚本而不是 Flyway 迁移：
--   本工程的主数据源是 order-service 库，Flyway 只管这一个库的迁移历史。
--   cs_ticket 是客服售后域资产，正式 schema 归客服平台工程管理（见 CsDbConfig 类注释：
--   本服务只读、不建表、不迁移）。若把建表塞进本工程 Flyway，会把 customer_service
--   的 DDL 混进 order-service 的迁移历史，两边 schema 演进从此互相污染。
--   因此这里给的是「手工执行一次的演示脚手架」，不参与任何自动迁移。
--
-- 什么时候需要执行：
--   只想演示 get_order / list_orders / 天气地理类工具 → 不需要，本脚本可跳过。
--   要演示 get_ticket / list_tickets → 必须执行，否则工具会返回「工单数据未初始化」提示。
--
-- 执行方式（MySQL 8.x）：
--   mysql -h 127.0.0.1 -P 3306 -u root -p < demo-setup/cs_ticket_demo.sql
--
-- 幂等性：全部使用 IF NOT EXISTS / INSERT IGNORE，可重复执行。
-- 安全性：数据全部虚构，不含真实姓名、手机号、地址；user_id 与订单归属同款演示账号。
-- =============================================================================

-- 1) 建库：与 application.yml 中 csdb.url 默认库名保持一致
CREATE DATABASE IF NOT EXISTS `customer_service`
  CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

USE `customer_service`;

-- 2) 建表：字段与客服平台工程 V14__ticket_schema.sql 保持一致，
--    并补上 V25 多租户加的 tenant_id 列（默认 platform），避免与真实 schema 漂移。
--    本服务只读，查询列见 TicketLookupService。
CREATE TABLE IF NOT EXISTS cs_ticket (
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    ticket_no VARCHAR(40) NOT NULL UNIQUE,
    user_id BIGINT NOT NULL,
    order_no VARCHAR(40) NULL,
    type VARCHAR(30) NOT NULL,
    title VARCHAR(150) NOT NULL,
    content VARCHAR(1000) NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'OPEN',
    idempotency_key VARCHAR(64) NOT NULL UNIQUE,
    tenant_id VARCHAR(32) NOT NULL DEFAULT 'platform',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    KEY idx_user_created (user_id, created_at),
    KEY idx_idem (idempotency_key),
    KEY idx_ticket_tenant (tenant_id, user_id)
);

-- 3) 演示账号与订单归属对照（与 V3/V4 订单绑定保持一致，供演示时对照）：
--      user_id = 2  → test-user  → 张先生 / 李女士 / 赵先生（订单 A100、B739 等）
--      user_id = 6  → cs_demo    → 陈女士（订单 ORD-202611-0014）
--      user_id = 7  → wsf_demo2  → 王先生（订单 C846，越权对照账号）
--    注意：工单与订单一样按 user_id 做归属过滤，跨账号查询会被拒（不泄露存在性）。

-- 4) 种子数据：每个演示账号 3 张不同状态工单，覆盖 OPEN / PROCESSING / RESOLVED
INSERT IGNORE INTO cs_ticket
  (ticket_no, user_id, order_no, type, title, content, status, idempotency_key) VALUES
-- cs_demo（userId=6，陈女士）
('TKT-20261110-0001', 6, 'ORD-202611-0014', '投诉', '上门师傅迟到未提前告知',
 '11月10日预约的安装服务，师傅迟到40分钟且未提前联系，要求记录投诉并改进服务。', 'PROCESSING', 'SEED-TKT-0001'),
('TKT-20261111-0002', 6, NULL, '报修', '油烟机启动异响',
 '油烟机开机后有金属摩擦异响，使用约8个月后出现，希望安排检修。', 'OPEN', 'SEED-TKT-0002'),
('TKT-20261112-0003', 6, NULL, '咨询', '以旧换新补贴咨询',
 '咨询家电以旧换新活动的补贴标准与参与条件，已得到解答。', 'RESOLVED', 'SEED-TKT-0003'),
-- wsf_demo2（userId=7，王先生）
('TKT-20261113-0004', 7, 'C846', '投诉', '商品外包装破损',
 '签收时发现外包装有明显压痕，内部商品外观无碍，要求登记并反馈仓储环节。', 'PROCESSING', 'SEED-TKT-0004'),
('TKT-20261114-0005', 7, NULL, '咨询', '发票开具方式咨询',
 '咨询电子发票的开具时限与获取方式，已告知可在订单详情页申请。', 'RESOLVED', 'SEED-TKT-0005'),
('TKT-20261115-0006', 7, NULL, '报修', '显示器偶发闪烁',
 '显示器使用约一年后偶发闪烁，已预约检测，等待师傅上门。', 'OPEN', 'SEED-TKT-0006'),
-- test-user（userId=2，张先生 / 李女士 / 赵先生共用）
('TKT-20261116-0007', 2, 'A100', '咨询', '订单发票抬头修改',
 '咨询已签收订单的发票抬头能否修改，已告知需在售后有效期内申请。', 'RESOLVED', 'SEED-TKT-0007'),
('TKT-20261117-0008', 2, 'B739', '投诉', '物流长时间无更新',
 '订单显示运输中但物流信息两天未更新，要求核实包裹位置。', 'PROCESSING', 'SEED-TKT-0008'),
('TKT-20261118-0009', 2, NULL, '报修', '键盘部分按键失灵',
 '机械键盘使用三个月后个别按键无响应，希望安排检修或更换。', 'OPEN', 'SEED-TKT-0009');

-- 5) 只读账号（可选）：application.yml 中 csdb.user/csdb.password 默认 cs_app / cs_app_pwd。
--    演示环境若沿用默认配置，需要建这个账号并授予 cs_ticket 只读权限；
--    若直接用 root 演示，可跳过本段。
CREATE USER IF NOT EXISTS 'cs_app'@'%' IDENTIFIED BY 'cs_app_pwd';
GRANT SELECT ON `customer_service`.cs_ticket TO 'cs_app'@'%';
FLUSH PRIVILEGES;

-- 6) 自检：应返回 9 行（3 个账号 × 3 张工单）
-- SELECT user_id, COUNT(*) AS ticket_count FROM cs_ticket GROUP BY user_id;

-- 订单归属绑定（2026-11-15）：修复订单越权查询漏洞（IDOR）。
-- 此前订单表没有任何客户归属字段，get_order 只按 order_no 查询且订单号为顺序编号，
-- 任意调用方可枚举查询任何人的收货人、地址、金额与物流。
-- customer_user_id 引用调用方平台的登录账号 ID：
--   6 = cs_demo（陈女士名下订单）、7 = wsf_demo2（王先生名下订单）。
ALTER TABLE `order` ADD COLUMN customer_user_id BIGINT NULL AFTER order_no;
UPDATE `order` SET customer_user_id = 6 WHERE recipient = '陈女士';
UPDATE `order` SET customer_user_id = 7 WHERE recipient = '王先生';

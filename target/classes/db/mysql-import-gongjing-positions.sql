-- 从旧 H2 库导入 gongjing 账号及其持仓到 MySQL
SET NAMES utf8mb4;
START TRANSACTION;

-- 导入 users
INSERT INTO users (id, username, password_hash, created_at) VALUES (33, 'gongjing', '$argon2i$v=19$m=65536,t=2,p=1$ZnRife8IqX+TX6CNCikjew$13xFADjjzEXywHCWd2LCtLBp7oR3U9uPUpO3tAKIpGU', '2026-03-23 14:54:13.778228');

-- 导入 fund_positions
INSERT INTO fund_positions (id, user_id, asset_type, market, code, name, currency, units, avg_cost, amount, last_buy_date, notes, created_at, updated_at) VALUES (33, 33, 'cn_fund', 'CN', '021075', '华夏中证沪深港黄金产业股票ETF发起式联接C', 'CNY', 199.71, 2.0142, 297.79, NULL, NULL, '2026-03-23 14:55:09.655958', '2026-03-23 14:55:09.655958');
INSERT INTO fund_positions (id, user_id, asset_type, market, code, name, currency, units, avg_cost, amount, last_buy_date, notes, created_at, updated_at) VALUES (66, 33, 'cn_fund', 'CN', '013309', '易方达恒生科技ETF联接(QDII)C', 'CNY', 236.0, 1.2688, 264.0, NULL, NULL, '2026-03-24 14:11:59.353649', '2026-03-24 14:11:59.353649');
INSERT INTO fund_positions (id, user_id, asset_type, market, code, name, currency, units, avg_cost, amount, last_buy_date, notes, created_at, updated_at) VALUES (68, 33, 'cn_fund', 'CN', '025491', '平安中证卫星产业指数C', 'CNY', 29.14, 1.3727, 32.4, NULL, NULL, '2026-03-24 17:05:34.521997', '2026-03-24 17:05:34.521997');
INSERT INTO fund_positions (id, user_id, asset_type, market, code, name, currency, units, avg_cost, amount, last_buy_date, notes, created_at, updated_at) VALUES (69, 33, 'cn_fund', 'CN', '017994', '方正富邦远见成长混合C', 'CNY', 146.38, 1.3663, 162.73, NULL, NULL, '2026-03-24 17:09:38.979008', '2026-03-24 17:09:38.979008');
INSERT INTO fund_positions (id, user_id, asset_type, market, code, name, currency, units, avg_cost, amount, last_buy_date, notes, created_at, updated_at) VALUES (102, 33, 'cn_fund', 'CN', '019172', '摩根纳斯达克100指数(QDII)人民币A', 'CNY', 100.0, 1.5, 150.0, NULL, NULL, '2026-03-25 00:27:06.28656', '2026-03-25 00:27:06.28656');
INSERT INTO fund_positions (id, user_id, asset_type, market, code, name, currency, units, avg_cost, amount, last_buy_date, notes, created_at, updated_at) VALUES (134, 33, 'cn_fund', 'CN', '007882', '易方达证券保险ETF联接C', 'CNY', 681.15, 1.1745, 723.18, NULL, NULL, '2026-03-25 09:32:25.077018', '2026-03-25 09:32:25.077018');
INSERT INTO fund_positions (id, user_id, asset_type, market, code, name, currency, units, avg_cost, amount, last_buy_date, notes, created_at, updated_at) VALUES (135, 33, 'cn_fund', 'CN', '016452', '南方纳斯达克100指数发起(QDII)A', 'CNY', 367.36, 2.0144, 709.74, NULL, NULL, '2026-03-25 09:34:00.11575', '2026-03-25 09:34:00.11575');

ALTER TABLE users AUTO_INCREMENT = 34;
ALTER TABLE fund_positions AUTO_INCREMENT = 136;

COMMIT;

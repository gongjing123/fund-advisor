CREATE DATABASE IF NOT EXISTS fund_advisor
  DEFAULT CHARACTER SET utf8mb4
  DEFAULT COLLATE utf8mb4_unicode_ci;

USE fund_advisor;

CREATE TABLE IF NOT EXISTS users (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '用户ID',
    username VARCHAR(64) NOT NULL COMMENT '登录用户名',
    password_hash VARCHAR(255) NOT NULL COMMENT '密码哈希',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_users_username (username)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户表';

CREATE TABLE IF NOT EXISTS fund_positions (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '持仓ID',
    user_id BIGINT NOT NULL COMMENT '用户ID',
    asset_type VARCHAR(20) NOT NULL COMMENT '资产类型',
    market VARCHAR(10) NOT NULL COMMENT '市场标识',
    code VARCHAR(32) NOT NULL COMMENT '基金或资产代码',
    name VARCHAR(128) NOT NULL COMMENT '基金或资产名称',
    currency VARCHAR(10) NOT NULL COMMENT '币种',
    units DOUBLE NOT NULL COMMENT '持有份额',
    avg_cost DOUBLE NOT NULL COMMENT '平均成本',
    amount DOUBLE NULL COMMENT '持仓金额',
    last_buy_date DATE NULL COMMENT '最近买入日期',
    notes TEXT NULL COMMENT '备注',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    CONSTRAINT fk_positions_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='基金持仓表';

CREATE INDEX idx_fund_positions_user_id ON fund_positions(user_id);
CREATE INDEX idx_fund_positions_asset_type ON fund_positions(asset_type);
CREATE INDEX idx_fund_positions_market ON fund_positions(market);
CREATE INDEX idx_fund_positions_code ON fund_positions(code);

CREATE TABLE IF NOT EXISTS advice_reports (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '建议报告ID',
    user_id BIGINT NOT NULL COMMENT '用户ID',
    mode VARCHAR(32) NOT NULL DEFAULT 'daily_advice' COMMENT '建议模式',
    input_snapshot_json LONGTEXT NOT NULL COMMENT '输入快照JSON',
    result_json LONGTEXT NOT NULL COMMENT '建议结果JSON',
    generated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '生成时间',
    PRIMARY KEY (id),
    CONSTRAINT fk_advice_reports_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='建议报告表';

CREATE INDEX idx_advice_reports_user_id ON advice_reports(user_id);
CREATE INDEX idx_advice_reports_mode ON advice_reports(mode);
CREATE INDEX idx_advice_reports_generated_at ON advice_reports(generated_at);

CREATE TABLE IF NOT EXISTS advice_tasks (
    task_id VARCHAR(64) NOT NULL COMMENT '任务ID',
    user_id BIGINT NOT NULL COMMENT '用户ID',
    status VARCHAR(20) NOT NULL COMMENT '任务状态',
    progress VARCHAR(255) NOT NULL COMMENT '进度描述',
    stage VARCHAR(64) DEFAULT 'queued' COMMENT '任务阶段',
    latest_text LONGTEXT NULL COMMENT '最新可见流式文本',
    stream_seq BIGINT NOT NULL DEFAULT 0 COMMENT '流式序号',
    stream_done TINYINT(1) NOT NULL DEFAULT 0 COMMENT '流式输出是否结束',
    stream_truncated TINYINT(1) NOT NULL DEFAULT 0 COMMENT '流式文本是否被截断',
    result_json LONGTEXT NULL COMMENT '结果JSON',
    error_message LONGTEXT NULL COMMENT '错误信息',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (task_id),
    CONSTRAINT fk_advice_tasks_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='建议生成任务表';

CREATE INDEX idx_advice_tasks_user_id ON advice_tasks(user_id);
CREATE INDEX idx_advice_tasks_status ON advice_tasks(status);

CREATE TABLE IF NOT EXISTS cn_fund_estimate_samples (
    id BIGINT NOT NULL AUTO_INCREMENT COMMENT '采样ID',
    fund_code VARCHAR(6) NOT NULL COMMENT '基金代码',
    fund_name VARCHAR(128) NULL COMMENT '基金名称',
    trade_date DATE NOT NULL COMMENT '交易日',
    estimate_time TIMESTAMP NOT NULL COMMENT '估值采样时间',
    estimate_nav DOUBLE NOT NULL COMMENT '预估净值',
    estimate_change_pct DOUBLE NULL COMMENT '预估涨跌幅',
    last_nav DOUBLE NULL COMMENT '上一净值',
    last_nav_date DATE NULL COMMENT '上一净值日期',
    source VARCHAR(32) NOT NULL DEFAULT 'eastmoney_fundgz' COMMENT '数据来源',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (id),
    CONSTRAINT uq_cn_fund_estimate_samples_code_time UNIQUE (fund_code, estimate_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='基金盘中估值采样表';

CREATE INDEX idx_cn_fund_estimate_samples_code_date_time
    ON cn_fund_estimate_samples(fund_code, trade_date, estimate_time);

CREATE INDEX idx_cn_fund_estimate_samples_trade_date
    ON cn_fund_estimate_samples(trade_date);

CREATE TABLE cn_fund_estimate_samples (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    fund_code VARCHAR(6) NOT NULL,
    fund_name VARCHAR(128) NULL,
    trade_date DATE NOT NULL,
    estimate_time TIMESTAMP NOT NULL,
    estimate_nav DOUBLE NOT NULL,
    estimate_change_pct DOUBLE NULL,
    last_nav DOUBLE NULL,
    last_nav_date DATE NULL,
    source VARCHAR(32) NOT NULL DEFAULT 'eastmoney_fundgz',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_cn_fund_estimate_samples_code_time UNIQUE (fund_code, estimate_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_cn_fund_estimate_samples_code_date_time ON cn_fund_estimate_samples(fund_code, trade_date, estimate_time);
CREATE INDEX idx_cn_fund_estimate_samples_trade_date ON cn_fund_estimate_samples(trade_date);

CREATE TABLE users (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    username VARCHAR(64) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE fund_positions (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    asset_type VARCHAR(20) NOT NULL,
    market VARCHAR(10) NOT NULL,
    code VARCHAR(32) NOT NULL,
    name VARCHAR(128) NOT NULL,
    currency VARCHAR(10) NOT NULL,
    units DOUBLE NOT NULL,
    avg_cost DOUBLE NOT NULL,
    amount DOUBLE NULL,
    last_buy_date DATE NULL,
    notes TEXT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_positions_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_fund_positions_user_id ON fund_positions(user_id);
CREATE INDEX idx_fund_positions_asset_type ON fund_positions(asset_type);
CREATE INDEX idx_fund_positions_market ON fund_positions(market);
CREATE INDEX idx_fund_positions_code ON fund_positions(code);

CREATE TABLE advice_reports (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    mode VARCHAR(32) NOT NULL DEFAULT 'daily_advice',
    input_snapshot_json LONGTEXT NOT NULL,
    result_json LONGTEXT NOT NULL,
    generated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_advice_reports_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_advice_reports_user_id ON advice_reports(user_id);
CREATE INDEX idx_advice_reports_mode ON advice_reports(mode);
CREATE INDEX idx_advice_reports_generated_at ON advice_reports(generated_at);

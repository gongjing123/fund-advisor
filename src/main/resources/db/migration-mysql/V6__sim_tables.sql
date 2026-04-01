CREATE TABLE sim_accounts (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '主键 ID',
    user_id BIGINT NOT NULL COMMENT '所属用户 ID',
    initial_principal DOUBLE NOT NULL COMMENT '模拟盘初始本金',
    cash_balance DOUBLE NOT NULL COMMENT '当前现金余额',
    status VARCHAR(20) NOT NULL COMMENT '账户状态',
    source_position_snapshot_json LONGTEXT NOT NULL COMMENT '初始化时真实持仓快照 JSON',
    last_run_date DATE NULL COMMENT '最近一次运行日期',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '更新时间',
    CONSTRAINT fk_sim_accounts_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI 模拟盘账户表';

CREATE TABLE sim_positions (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '主键 ID',
    account_id BIGINT NOT NULL COMMENT '关联模拟账户 ID',
    asset_type VARCHAR(20) NOT NULL COMMENT '资产类型：cn_fund/cn_etf/us_etf',
    market VARCHAR(10) NOT NULL COMMENT '市场：CN/US',
    code VARCHAR(32) NOT NULL COMMENT '标的代码',
    name VARCHAR(128) NOT NULL COMMENT '标的名称',
    currency VARCHAR(10) NOT NULL COMMENT '币种：CNY/USD',
    units DOUBLE NOT NULL COMMENT '当前持仓份额',
    avg_cost DOUBLE NOT NULL COMMENT '当前持仓成本',
    amount DOUBLE NULL COMMENT '当前持仓金额',
    last_buy_date DATE NULL COMMENT '最近一次买入日期',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '更新时间',
    CONSTRAINT fk_sim_positions_account FOREIGN KEY (account_id) REFERENCES sim_accounts(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI 模拟盘持仓快照表';

CREATE TABLE sim_runs (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '主键 ID',
    account_id BIGINT NOT NULL COMMENT '关联模拟账户 ID',
    user_id BIGINT NOT NULL COMMENT '所属用户 ID',
    run_date DATE NOT NULL COMMENT '本次运行日期',
    status VARCHAR(20) NOT NULL COMMENT '运行状态：queued/running/completed/failed',
    progress VARCHAR(255) NULL COMMENT '运行进度描述',
    input_snapshot_json LONGTEXT NOT NULL COMMENT '运行输入快照 JSON',
    result_json LONGTEXT NULL COMMENT 'AI 决策结果 JSON',
    starting_asset DOUBLE NOT NULL COMMENT '运行开始时总资产',
    ending_asset DOUBLE NULL COMMENT '运行结束时总资产',
    cash_balance DOUBLE NULL COMMENT '运行结束时现金余额',
    market_value DOUBLE NULL COMMENT '运行结束时持仓市值',
    error_message TEXT NULL COMMENT '失败原因',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '更新时间',
    CONSTRAINT fk_sim_runs_account FOREIGN KEY (account_id) REFERENCES sim_accounts(id) ON DELETE CASCADE,
    CONSTRAINT fk_sim_runs_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI 模拟盘运行记录表';

CREATE TABLE sim_trades (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '主键 ID',
    account_id BIGINT NOT NULL COMMENT '关联模拟账户 ID',
    run_id BIGINT NOT NULL COMMENT '关联运行记录 ID',
    action VARCHAR(20) NOT NULL COMMENT '交易动作：BUY/SELL/CLOSE',
    asset_type VARCHAR(20) NOT NULL COMMENT '资产类型：cn_fund/cn_etf/us_etf',
    market VARCHAR(10) NOT NULL COMMENT '市场：CN/US',
    code VARCHAR(32) NOT NULL COMMENT '标的代码',
    name VARCHAR(128) NOT NULL COMMENT '标的名称',
    currency VARCHAR(10) NOT NULL COMMENT '币种：CNY/USD',
    units DOUBLE NOT NULL COMMENT '本次交易份额',
    price DOUBLE NOT NULL COMMENT '成交价格或净值',
    amount DOUBLE NOT NULL COMMENT '本次交易金额',
    trade_date DATE NOT NULL COMMENT '交易日期',
    reason TEXT NULL COMMENT 'AI 交易原因',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '更新时间',
    CONSTRAINT fk_sim_trades_account FOREIGN KEY (account_id) REFERENCES sim_accounts(id) ON DELETE CASCADE,
    CONSTRAINT fk_sim_trades_run FOREIGN KEY (run_id) REFERENCES sim_runs(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI 模拟盘交易流水表';

CREATE INDEX idx_sim_accounts_user_id ON sim_accounts(user_id);
CREATE INDEX idx_sim_positions_account_id ON sim_positions(account_id);
CREATE INDEX idx_sim_positions_code ON sim_positions(code);
CREATE INDEX idx_sim_runs_account_id ON sim_runs(account_id);
CREATE INDEX idx_sim_runs_user_id ON sim_runs(user_id);
CREATE INDEX idx_sim_runs_run_date ON sim_runs(run_date);
CREATE INDEX idx_sim_trades_account_id ON sim_trades(account_id);
CREATE INDEX idx_sim_trades_run_id ON sim_trades(run_id);
CREATE INDEX idx_sim_trades_trade_date ON sim_trades(trade_date);

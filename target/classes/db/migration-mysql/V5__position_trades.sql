CREATE TABLE position_trades (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY COMMENT '主键 ID',
    user_id BIGINT NOT NULL COMMENT '所属用户 ID',
    position_id BIGINT NOT NULL COMMENT '关联持仓 ID',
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
    notes TEXT NULL COMMENT '交易备注',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '更新时间',
    CONSTRAINT fk_position_trades_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT fk_position_trades_position FOREIGN KEY (position_id) REFERENCES fund_positions(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='真实持仓交易流水表';

CREATE INDEX idx_position_trades_user_id ON position_trades(user_id);
CREATE INDEX idx_position_trades_position_id ON position_trades(position_id);
CREATE INDEX idx_position_trades_trade_date ON position_trades(trade_date);
CREATE INDEX idx_position_trades_action ON position_trades(action);

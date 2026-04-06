ALTER TABLE position_trades
    ADD COLUMN effective_date DATE NOT NULL DEFAULT (CURRENT_DATE),
    ADD COLUMN status VARCHAR(20) NOT NULL DEFAULT 'EFFECTIVE' COMMENT '交易状态：PENDING/EFFECTIVE';

UPDATE position_trades
SET effective_date = trade_date,
    status = 'EFFECTIVE'
WHERE effective_date IS NULL OR status IS NULL;

CREATE INDEX idx_position_trades_effective_date ON position_trades(effective_date);
CREATE INDEX idx_position_trades_status ON position_trades(status);

ALTER TABLE sim_trades
    ADD COLUMN effective_date DATE NOT NULL DEFAULT (CURRENT_DATE),
    ADD COLUMN status VARCHAR(20) NOT NULL DEFAULT 'EFFECTIVE' COMMENT '交易状态：PENDING/EFFECTIVE';

UPDATE sim_trades
SET effective_date = trade_date,
    status = 'EFFECTIVE'
WHERE effective_date IS NULL OR status IS NULL;

CREATE INDEX idx_sim_trades_effective_date ON sim_trades(effective_date);
CREATE INDEX idx_sim_trades_status ON sim_trades(status);

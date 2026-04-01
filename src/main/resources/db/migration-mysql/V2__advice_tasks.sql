CREATE TABLE advice_tasks (
    task_id VARCHAR(64) PRIMARY KEY,
    user_id BIGINT NOT NULL,
    status VARCHAR(20) NOT NULL,
    progress VARCHAR(255) NOT NULL,
    result_json LONGTEXT NULL,
    error_message LONGTEXT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_advice_tasks_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_advice_tasks_user_id ON advice_tasks(user_id);
CREATE INDEX idx_advice_tasks_status ON advice_tasks(status);

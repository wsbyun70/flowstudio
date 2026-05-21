CREATE TABLE IF NOT EXISTS production_event (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    ceid        VARCHAR(64),
    rptid       VARCHAR(64),
    received_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    raw_body    CLOB
);

CREATE TABLE IF NOT EXISTS users (
    username      VARCHAR(64)  PRIMARY KEY,
    password_hash VARCHAR(255) NOT NULL,
    enabled       BOOLEAN DEFAULT TRUE
);

CREATE TABLE IF NOT EXISTS user_roles (
    username VARCHAR(64) NOT NULL,
    role     VARCHAR(32) NOT NULL,
    PRIMARY KEY (username, role),
    FOREIGN KEY (username) REFERENCES users(username) ON DELETE CASCADE
);

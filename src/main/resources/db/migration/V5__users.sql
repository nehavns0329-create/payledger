CREATE TABLE app_users (
                           id UUID PRIMARY KEY,
                           username VARCHAR(50) NOT NULL UNIQUE,
                           password_hash VARCHAR(100) NOT NULL,
                           role VARCHAR(20) NOT NULL,
                           created_at TIMESTAMPTZ NOT NULL
);
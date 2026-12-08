CREATE TABLE accounts (
                          id UUID PRIMARY KEY,
                          holder_name VARCHAR(120) NOT NULL,
                          account_number VARCHAR(20) NOT NULL UNIQUE,
                          balance NUMERIC(19,2) NOT NULL CHECK (balance >= 0),
                          currency VARCHAR(3) NOT NULL,
                          version BIGINT NOT NULL DEFAULT 0,
                          created_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE payments (
                          id UUID PRIMARY KEY,
                          idempotency_key VARCHAR(100) NOT NULL UNIQUE,
                          from_account_id UUID NOT NULL REFERENCES accounts(id),
                          to_account_id UUID NOT NULL REFERENCES accounts(id),
                          amount NUMERIC(19,2) NOT NULL CHECK (amount > 0),
                          currency VARCHAR(3) NOT NULL,
                          status VARCHAR(20) NOT NULL,
                          created_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE ledger_entries (
                                id UUID PRIMARY KEY,
                                payment_id UUID NOT NULL REFERENCES payments(id),
                                account_id UUID NOT NULL REFERENCES accounts(id),
                                entry_type VARCHAR(10) NOT NULL,
                                amount NUMERIC(19,2) NOT NULL CHECK (amount > 0),
                                created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_ledger_payment ON ledger_entries(payment_id);
CREATE INDEX idx_ledger_account ON ledger_entries(account_id);
ALTER TABLE accounts ADD COLUMN opening_balance NUMERIC(19,2);

-- Backfill existing accounts: opening = balance - credits + debits
UPDATE accounts a
SET opening_balance = a.balance
                          - COALESCE((SELECT SUM(l.amount) FROM ledger_entries l
                                      WHERE l.account_id = a.id AND l.entry_type = 'CREDIT'), 0)
    + COALESCE((SELECT SUM(l.amount) FROM ledger_entries l
                WHERE l.account_id = a.id AND l.entry_type = 'DEBIT'), 0);

ALTER TABLE accounts ALTER COLUMN opening_balance SET NOT NULL;
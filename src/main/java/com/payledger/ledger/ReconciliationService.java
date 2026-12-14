package com.payledger.ledger;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class ReconciliationService {

    // Every payment must have exactly 2 ledger entries (1 debit + 1 credit) with equal totals.
    private static final String UNBALANCED_PAYMENTS = """
            SELECT payment_id,
                   SUM(CASE WHEN entry_type = 'DEBIT'  THEN amount ELSE 0 END) AS debits,
                   SUM(CASE WHEN entry_type = 'CREDIT' THEN amount ELSE 0 END) AS credits,
                   COUNT(*) AS entries
            FROM ledger_entries
            GROUP BY payment_id
            HAVING SUM(CASE WHEN entry_type = 'DEBIT'  THEN amount ELSE 0 END)
                <> SUM(CASE WHEN entry_type = 'CREDIT' THEN amount ELSE 0 END)
                OR COUNT(*) <> 2
            """;

    // Every account: opening balance + credits - debits must equal the stored balance.
    private static final String MISMATCHED_ACCOUNTS = """
            SELECT * FROM (
                SELECT a.id, a.balance, a.opening_balance,
                       COALESCE(SUM(CASE WHEN l.entry_type = 'CREDIT' THEN l.amount END), 0) AS credits,
                       COALESCE(SUM(CASE WHEN l.entry_type = 'DEBIT'  THEN l.amount END), 0) AS debits
                FROM accounts a
                LEFT JOIN ledger_entries l ON l.account_id = a.id
                GROUP BY a.id, a.balance, a.opening_balance
            ) t
            WHERE t.opening_balance + t.credits - t.debits <> t.balance
            """;

    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public ReconciliationReport run() {
        List<String> issues = new ArrayList<>();

        issues.addAll(jdbc.query(UNBALANCED_PAYMENTS, (rs, i) ->
                "Payment " + rs.getString("payment_id") + " is unbalanced: debits="
                        + rs.getBigDecimal("debits") + ", credits=" + rs.getBigDecimal("credits")
                        + ", entries=" + rs.getInt("entries")));

        issues.addAll(jdbc.query(MISMATCHED_ACCOUNTS, (rs, i) ->
                "Account " + rs.getString("id") + " balance " + rs.getBigDecimal("balance")
                        + " does not match ledger (expected "
                        + rs.getBigDecimal("opening_balance").add(rs.getBigDecimal("credits"))
                        .subtract(rs.getBigDecimal("debits")) + ")"));

        if (!issues.isEmpty()) {
            log.error("Reconciliation found {} issue(s)", issues.size());
        }
        return new ReconciliationReport(Instant.now(), issues.isEmpty(), issues);
    }
}
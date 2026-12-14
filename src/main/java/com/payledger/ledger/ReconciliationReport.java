package com.payledger.ledger;

import java.time.Instant;
import java.util.List;

public record ReconciliationReport(Instant checkedAt, boolean consistent, List<String> issues) {
}
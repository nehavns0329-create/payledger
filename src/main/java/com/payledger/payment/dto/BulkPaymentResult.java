package com.payledger.payment.dto;

import java.util.List;

public record BulkPaymentResult(String batchId, int total, int succeeded, int failed,
                                List<BulkRowResult> rows) {
}
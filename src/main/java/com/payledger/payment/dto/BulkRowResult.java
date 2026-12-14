package com.payledger.payment.dto;

import java.util.UUID;

public record BulkRowResult(int row, String status, UUID paymentId, String error) {
}
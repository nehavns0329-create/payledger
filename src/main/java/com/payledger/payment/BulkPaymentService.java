package com.payledger.payment;

import com.payledger.payment.dto.BulkPaymentResult;
import com.payledger.payment.dto.BulkRowResult;
import com.payledger.payment.dto.CreatePaymentRequest;
import com.payledger.payment.dto.PaymentResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class BulkPaymentService {

    static final int MAX_ROWS = 1000;
    private static final String EXPECTED_HEADER = "fromAccountId,toAccountId,amount,currency";

    private final PaymentService paymentService;

    // Not @Transactional on purpose: every row commits in its own transaction
    // inside PaymentService.transfer, so one bad row never rolls back the good ones.
    public BulkPaymentResult process(String batchId, InputStream csv) throws IOException {
        List<BulkRowResult> results = new ArrayList<>();

        try (BufferedReader reader = new BufferedReader(new InputStreamReader(csv, StandardCharsets.UTF_8))) {
            String header = reader.readLine();
            if (header == null || !header.replace(" ", "").equalsIgnoreCase(EXPECTED_HEADER)) {
                throw new IllegalArgumentException("CSV header must be: " + EXPECTED_HEADER);
            }

            String line;
            int row = 0;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                row++;
                if (row > MAX_ROWS) {
                    throw new IllegalArgumentException("Too many rows. Maximum is " + MAX_ROWS);
                }
                results.add(processRow(batchId, row, line));
            }
        }

        int succeeded = (int) results.stream().filter(r -> "SUCCESS".equals(r.status())).count();
        log.info("Bulk batch {} finished: {} succeeded, {} failed", batchId, succeeded, results.size() - succeeded);
        return new BulkPaymentResult(batchId, results.size(), succeeded, results.size() - succeeded, results);
    }

    private BulkRowResult processRow(String batchId, int row, String line) {
        try {
            String[] cols = line.split(",", -1);
            if (cols.length != 4) {
                return failed(row, "expected 4 columns but found " + cols.length);
            }

            BigDecimal amount = new BigDecimal(cols[2].trim());
            if (amount.signum() <= 0) {
                return failed(row, "amount must be greater than zero");
            }
            if (amount.scale() > 2) {
                return failed(row, "amount can have at most 2 decimal places");
            }

            CreatePaymentRequest request = new CreatePaymentRequest(
                    UUID.fromString(cols[0].trim()),
                    UUID.fromString(cols[1].trim()),
                    amount,
                    cols[3].trim().toUpperCase());

            PaymentResponse response = paymentService.transfer("bulk-" + batchId + "-" + row, request);
            return new BulkRowResult(row, "SUCCESS", response.id(), null);
        } catch (IllegalArgumentException e) {
            return failed(row, "invalid value: " + e.getMessage());
        } catch (RuntimeException e) {
            return failed(row, e.getMessage());
        }
    }

    private BulkRowResult failed(int row, String error) {
        return new BulkRowResult(row, "FAILED", null, error);
    }
}
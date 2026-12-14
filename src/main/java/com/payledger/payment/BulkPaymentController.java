package com.payledger.payment;

import com.payledger.payment.dto.BulkPaymentResult;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;

@RestController
@RequestMapping("/api/v1/payments/bulk")
@RequiredArgsConstructor
public class BulkPaymentController {

    private final BulkPaymentService bulkPaymentService;

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public BulkPaymentResult upload(@RequestHeader("Batch-Id") String batchId,
                                    @RequestParam("file") MultipartFile file) throws IOException {
        if (batchId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Batch-Id must not be blank");
        }
        if (file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "file is empty");
        }
        try {
            return bulkPaymentService.process(batchId, file.getInputStream());
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }
}
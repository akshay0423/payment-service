package com.delivery.payment.controller;

import com.delivery.payment.dto.PaymentRequestDTO;
import com.delivery.payment.dto.PaymentResponseDTO;
import com.delivery.payment.service.PaymentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/v1/payments")
@Tag(name = "Payment Management", description = "API for processing charges and refunds")
public class PaymentController {

    private final PaymentService paymentService;

    @Autowired
    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping("/charge")
    @Operation(summary = "Charge a payment method",
            description = "Charges a payment. This endpoint is IDEMPOTENT and requires an 'Idempotency-Key' header.")
    public ResponseEntity<PaymentResponseDTO> chargePayment(
            @Valid @RequestBody PaymentRequestDTO request,
            @RequestHeader("Idempotency-Key") String idempotencyKey) {

        PaymentResponseDTO response = paymentService.processCharge(request, idempotencyKey);

        if (response.getStatus().equals("SUCCESS") || response.getStatus().equals("PENDING")) {
            return new ResponseEntity<>(response, HttpStatus.CREATED);
        } else {
            return new ResponseEntity<>(response, HttpStatus.BAD_REQUEST);
        }
    }
}
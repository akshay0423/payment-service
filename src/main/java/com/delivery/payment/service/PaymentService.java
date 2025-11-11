package com.delivery.payment.service;

import com.delivery.payment.dto.PaymentRequestDTO;
import com.delivery.payment.dto.PaymentResponseDTO;
import com.delivery.payment.exception.IdempotencyException;
import com.delivery.payment.exception.PaymentException;
import com.delivery.payment.model.IdempotencyKey;
import com.delivery.payment.model.Payment;
import com.delivery.payment.model.PaymentStatus;
import com.delivery.payment.repository.IdempotencyKeyRepository;
import com.delivery.payment.repository.PaymentRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

@Service
public class PaymentService {

    private final PaymentRepository paymentRepository;
    private final IdempotencyKeyRepository idempotencyKeyRepository;
    private final ObjectMapper objectMapper;

    @Autowired
    public PaymentService(PaymentRepository paymentRepository,
                          IdempotencyKeyRepository idempotencyKeyRepository) {
        this.paymentRepository = paymentRepository;
        this.idempotencyKeyRepository = idempotencyKeyRepository;
        this.objectMapper = new ObjectMapper();
    }

    @Transactional(isolation = Isolation.SERIALIZABLE)
    public PaymentResponseDTO processCharge(PaymentRequestDTO request, String idempotencyKey) {
        if (idempotencyKey == null) {
            throw new PaymentException("Idempotency-Key header is missing.");
        }

        // 1. Check if this key has been processed
        Optional<IdempotencyKey> keyOpt = idempotencyKeyRepository.findById(idempotencyKey);
        if (keyOpt.isPresent()) {
            IdempotencyKey key = keyOpt.get();
            // 2. If it's still being processed, throw a conflict
            if (key.getResponseBody() == null) {
                throw new IdempotencyException("Request with this key is already being processed.");
            }
            // 3. If it's finished, return the saved response
            return readSavedResponse(key.getResponseBody());
        }

        // 4. This is a new request. Lock the key.
        idempotencyKeyRepository.save(new IdempotencyKey(idempotencyKey));

        Payment payment;
        try {
            // 5. Process the payment (Simulated)
            payment = simulatePaymentGateway(request);
        } catch (Exception e) {
            payment = createFailedPayment(request, e.getMessage());
        }

        // 6. Save the final payment object
        Payment savedPayment = paymentRepository.save(payment);
        PaymentResponseDTO response = convertToDTO(savedPayment);

        // 7. Save the response against the key and unlock
        saveResponseToKey(idempotencyKey, response);
        return response;
    }

    private Payment simulatePaymentGateway(PaymentRequestDTO request) {
        try {
            Thread.sleep(500);
        } catch (InterruptedException e) { /* ignored */ }

        if ("COD".equals(request.getMethod()) || request.getAmount().doubleValue() < 10) {
            return createPayment(request, PaymentStatus.PENDING, "COD-Pending-Collection");
        }

        if (Math.random() < 0.1) {
            throw new PaymentException("Payment Gateway: Card Declined (Insufficient Funds)");
        }

        String reference = "ch_" + UUID.randomUUID().toString().replace("-", "");
        return createPayment(request, PaymentStatus.SUCCESS, reference);
    }

    private Payment createFailedPayment(PaymentRequestDTO request, String reason) {
        return createPayment(request, PaymentStatus.FAILED, reason);
    }

    private Payment createPayment(PaymentRequestDTO request, PaymentStatus status, String reference) {
        Payment payment = new Payment();
        payment.setOrderId(request.getOrderId());
        payment.setAmount(request.getAmount());
        payment.setMethod(request.getMethod());
        payment.setStatus(status);
        payment.setReference(reference);
        return payment;
    }

    private PaymentResponseDTO convertToDTO(Payment payment) {
        PaymentResponseDTO dto = new PaymentResponseDTO();
        dto.setPaymentId(payment.getPaymentId());
        dto.setOrderId(payment.getOrderId());
        dto.setStatus(payment.getStatus().name());
        dto.setAmount(payment.getAmount());
        dto.setReference(payment.getReference());
        dto.setMessage("Payment " + payment.getStatus().name().toLowerCase());
        return dto;
    }

    private void saveResponseToKey(String key, PaymentResponseDTO response) {
        try {
            IdempotencyKey keyEntity = idempotencyKeyRepository.findById(key)
                    .orElseThrow(() -> new PaymentException("Idempotency key not found. This should not happen."));
            keyEntity.setResponseBody(objectMapper.writeValueAsString(response));
            keyEntity.setResponseStatus(response.getStatus().equals("SUCCESS") ? 201 : 400);
            idempotencyKeyRepository.save(keyEntity);
        } catch (Exception e) {
            throw new PaymentException("Failed to save idempotency response: " + e.getMessage());
        }
    }

    private PaymentResponseDTO readSavedResponse(String json) {
        try {
            return objectMapper.readValue(json, PaymentResponseDTO.class);
        } catch (Exception e) {
            throw new PaymentException("Failed to read saved response: " + e.getMessage());
        }
    }
}
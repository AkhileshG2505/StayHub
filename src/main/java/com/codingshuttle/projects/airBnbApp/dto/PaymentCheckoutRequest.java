package com.codingshuttle.projects.airBnbApp.dto;
import java.math.BigDecimal;

public record PaymentCheckoutRequest(
        Long bookingId,
        BigDecimal amount,
        String hotelName,
        String roomType,
        String customerName,
        String customerEmail,
        String successUrl,
        String cancelUrl
) {}
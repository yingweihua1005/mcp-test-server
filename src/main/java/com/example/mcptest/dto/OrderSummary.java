package com.example.mcptest.dto;

import com.fasterxml.jackson.annotation.JsonFormat;

import java.time.LocalDateTime;

public record OrderSummary(String orderNo, String orderStatus,
                           @JsonFormat(pattern = OrderView.DATE_TIME) LocalDateTime placedAt,
                           int totalCents, String recipient, String destination) {}

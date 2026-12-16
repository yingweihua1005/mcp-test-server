package com.example.mcptest.dto;

public record TicketView(String ticketNo, Long userId, String orderNo, String type, String title,
                         String content, String status, String createdAt, String updatedAt) {}

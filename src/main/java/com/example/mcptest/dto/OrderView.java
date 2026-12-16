package com.example.mcptest.dto;

import com.fasterxml.jackson.annotation.JsonFormat;

import java.time.LocalDateTime;
import java.util.List;

public record OrderView(boolean simulated, String orderNo,
                        @JsonFormat(pattern = OrderView.DATE_TIME) LocalDateTime placedAt,
                        String orderStatus, String currency, List<Product> products, int freightCents,
                        int totalCents, String recipient, String maskedPhone, String destination, Logistics logistics) {
    static final String DATE_TIME = "yyyy-MM-dd HH:mm:ss";

    public record Product(String sku, String name, String specification, int quantity, int unitPriceCents,
                          int subtotalCents) {}

    public record Logistics(String carrier, String trackingNo, String status,
                            @JsonFormat(pattern = DATE_TIME) LocalDateTime estimatedDelivery,
                            String signedBy, List<Event> events) {}

    public record Event(@JsonFormat(pattern = DATE_TIME) LocalDateTime time, String location,
                        String status, String description) {}
}

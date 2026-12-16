package com.example.mcptest.repository;

import com.example.mcptest.dto.OrderSummary;
import com.example.mcptest.dto.OrderView.Event;
import com.example.mcptest.dto.OrderView.Product;
import com.example.mcptest.observability.Traced;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public class OrderRepository {
    private final JdbcClient db;

    public OrderRepository(JdbcClient db) {
        this.db = db;
    }

    public record OrderRow(long id, String orderNo, LocalDateTime placedAt, String orderStatus, String currency,
                            int freightCents, int totalCents, String recipient, String maskedPhone, String destination,
                            String carrier, String trackingNo, String logisticsStatus, LocalDateTime estimatedDelivery,
                            String signedBy) {}

    public List<OrderSummary> findByUserId(long userId, int limit) {
        try (var timing = Traced.measure("db")) {
            return db.sql("""
                    SELECT order_no, order_status, placed_at, total_cents, recipient, destination
                    FROM `order` WHERE customer_user_id = ?
                    ORDER BY placed_at DESC, id DESC LIMIT ?
                    """).params(userId, limit).query(OrderSummary.class).list();
        }
    }

    public Optional<OrderRow> findByOrderNoAndUserId(String orderNo, long userId) {
        try (var timing = Traced.measure("db")) {
            return db.sql("""
                    SELECT id, order_no, placed_at, order_status, currency, freight_cents, total_cents,
                           recipient, masked_phone, destination, carrier, tracking_no, logistics_status,
                           estimated_delivery, signed_by
                    FROM `order` WHERE order_no = ? AND customer_user_id = ?
                    """).params(orderNo, userId).query(OrderRow.class).optional();
        }
    }

    public List<Product> findProducts(long orderId) {
        try (var timing = Traced.measure("db")) {
            return db.sql("""
                    SELECT p.sku, p.name, p.specification, i.quantity, i.unit_price_cents, i.subtotal_cents
                    FROM order_item i JOIN product p ON p.id = i.product_id
                    WHERE i.order_id = ? ORDER BY p.id
                    """).param(orderId).query(Product.class).list();
        }
    }

    public List<Event> findEvents(long orderId) {
        try (var timing = Traced.measure("db")) {
            return db.sql("""
                    SELECT event_time AS `time`, location, status, description
                    FROM order_logistics_event WHERE order_id = ? ORDER BY event_time, id
                    """).param(orderId).query(Event.class).list();
        }
    }
}

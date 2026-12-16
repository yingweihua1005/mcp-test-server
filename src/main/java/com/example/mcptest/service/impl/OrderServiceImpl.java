package com.example.mcptest.service.impl;

import com.example.mcptest.dto.OrderSummary;
import com.example.mcptest.dto.OrderView;
import com.example.mcptest.dto.OrderView.Logistics;
import com.example.mcptest.repository.OrderRepository;
import com.example.mcptest.service.OrderService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Service
@Transactional(readOnly = true)
public class OrderServiceImpl implements OrderService {
    private static final int LIST_LIMIT = 50;
    private final OrderRepository orders;

    public OrderServiceImpl(OrderRepository orders) {
        this.orders = orders;
    }

    @Override
    public Optional<OrderView> find(String orderNo, long userId) {
        return orders.findByOrderNoAndUserId(orderNo, userId).map(this::loadDetails);
    }

    private OrderView loadDetails(OrderRepository.OrderRow order) {
        // 仅在确认订单归属后，才按内部 ID 加载商品和物流。
        var products = orders.findProducts(order.id());
        var events = orders.findEvents(order.id());
        var logistics = new Logistics(order.carrier(), order.trackingNo(), order.logisticsStatus(),
                order.estimatedDelivery(), order.signedBy(), events);
        return new OrderView(true, order.orderNo(), order.placedAt(), order.orderStatus(), order.currency(),
                products, order.freightCents(), order.totalCents(), order.recipient(), order.maskedPhone(),
                order.destination(), logistics);
    }

    @Override
    public List<OrderSummary> listFor(long userId) {
        return orders.findByUserId(userId, LIST_LIMIT);
    }
}

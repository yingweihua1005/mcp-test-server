package com.example.mcptest.service;

import com.example.mcptest.dto.OrderSummary;
import com.example.mcptest.dto.OrderView;

import java.util.List;
import java.util.Optional;

public interface OrderService {
    Optional<OrderView> find(String orderNo, long userId);

    List<OrderSummary> listFor(long userId);
}

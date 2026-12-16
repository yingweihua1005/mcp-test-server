package com.example.mcptest.service;

import com.example.mcptest.dto.TicketView;

import java.util.List;
import java.util.Optional;

public interface TicketService {
    Optional<TicketView> find(String ticketNo, long userId);

    List<TicketView> listFor(long userId);
}

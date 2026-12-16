package com.example.mcptest.service.impl;

import com.example.mcptest.dto.TicketView;
import com.example.mcptest.repository.TicketRepository;
import com.example.mcptest.service.TicketService;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

@Service
public class TicketServiceImpl implements TicketService {
    private static final int LIST_LIMIT = 20;
    private final TicketRepository tickets;

    public TicketServiceImpl(TicketRepository tickets) {
        this.tickets = tickets;
    }

    @Override
    public Optional<TicketView> find(String ticketNo, long userId) {
        return tickets.findByTicketNoAndUserId(ticketNo, userId);
    }

    @Override
    public List<TicketView> listFor(long userId) {
        return tickets.findByUserId(userId, LIST_LIMIT);
    }
}

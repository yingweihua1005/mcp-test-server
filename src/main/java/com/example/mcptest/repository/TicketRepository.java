package com.example.mcptest.repository;

import com.example.mcptest.dto.TicketView;
import com.example.mcptest.exception.TicketDataNotInitializedException;
import com.example.mcptest.observability.Traced;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public class TicketRepository {
    private static final String SELECT = """
            SELECT ticket_no, user_id, order_no, type, title, content, status, created_at, updated_at
            FROM cs_ticket WHERE user_id = ?
            """;
    private final JdbcClient db;

    public TicketRepository(@Qualifier("ticketDb") JdbcClient db) {
        this.db = db;
    }

    public Optional<TicketView> findByTicketNoAndUserId(String ticketNo, long userId) {
        return query(SELECT + "AND ticket_no = ? LIMIT 1", userId, ticketNo).stream().findFirst();
    }

    public List<TicketView> findByUserId(long userId, int limit) {
        return query(SELECT + "ORDER BY created_at DESC LIMIT ?", userId, limit);
    }

    private List<TicketView> query(String sql, Object... params) {
        try (var timing = Traced.measure("db")) {
            return db.sql(sql).params(params).query((rs, row) -> new TicketView(
                    rs.getString("ticket_no"), rs.getLong("user_id"), rs.getString("order_no"),
                    rs.getString("type"), rs.getString("title"), rs.getString("content"), rs.getString("status"),
                    rs.getObject("created_at", LocalDateTime.class).toString(),
                    rs.getObject("updated_at", LocalDateTime.class).toString())).list();
        } catch (DataAccessException e) {
            // MySQL 1049 和 1146 分别表示库和表尚未创建。
            if (e.getMostSpecificCause() instanceof SQLException cause
                    && (cause.getErrorCode() == 1049 || cause.getErrorCode() == 1146)) {
                throw new TicketDataNotInitializedException(e);
            }
            throw e;
        }
    }
}

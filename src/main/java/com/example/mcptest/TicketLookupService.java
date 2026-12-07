package com.example.mcptest;

import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Map;

/**
 * 工单查询（只读，跨库 customer_service.cs_ticket）。
 *
 * <p>归属过滤与订单同款纪律：ticket_no 存在但不属于该用户时与不存在同样返回 null
 * （不泄露存在性）；列表只返回当前用户名下工单。
 *
 * <p><b>建表归属</b>：cs_ticket 的 schema 归客服平台工程 Flyway 管理，本服务只读、不建表、不迁移。
 * 因此在干净环境（仅执行了本工程 Flyway）里，该表与 customer_service 库可能都不存在。
 * 为了让演示者拿到明确指引而不是原始 SQLException，本类把「库/表不存在」翻译成
 * 可执行的提示（{@link #NOT_INITIALIZED_HINT}）；其他数据库异常照常上抛，不吞错。
 */
@Service
class TicketLookupService {

    private static final int LIST_LIMIT = 20;

    /** 查询列：只取工具需要的字段，不 SELECT *，避免把 idempotency_key / tenant_id 等内部字段带出去。 */
    private static final String COLUMNS =
            "SELECT ticket_no,user_id,order_no,type,title,content,status,created_at,updated_at FROM cs_ticket ";

    /** 工单数据未初始化时返回给调用方的统一提示（不暴露库名/表名等实现细节）。 */
    static final String NOT_INITIALIZED_HINT =
            "工单数据未初始化：当前环境不存在工单表。请先执行 demo-setup/cs_ticket_demo.sql 初始化演示工单数据，"
                    + "或直接使用订单类工具（get_order / list_orders）进行演示。";

    /** MySQL 错误码：表不存在（ER_NO_SUCH_TABLE）。 */
    private static final int MYSQL_ERR_NO_SUCH_TABLE = 1146;
    /** MySQL 错误码：数据库不存在（ER_BAD_DB_ERROR）。 */
    private static final int MYSQL_ERR_BAD_DB = 1049;

    /** 工单视图：只暴露查询所需字段，不外泄 idempotency_key 等内部字段。 */
    record TicketView(String ticketNo, Long userId, String orderNo, String type,
                      String title, String content, String status,
                      String createdAt, String updatedAt) {}

    private final JdbcTemplate csDb;

    /**
     * 构造工单查询服务。
     *
     * @param csJdbcTemplate 客服库只读 JdbcTemplate（由 {@link CsDbConfig} 提供，
     *                       刻意不暴露 DataSource Bean，以免破坏主数据源装配）
     */
    TicketLookupService(JdbcTemplate csJdbcTemplate) {
        this.csDb = csJdbcTemplate;
    }

    /**
     * 按工单号查单（带归属过滤）。
     *
     * <p>在 get_ticket 工具链路中被调用：调用方身份已由 CallerAuth 校验通过，
     * 这里再用 userId 做一次数据层归属过滤，防止越权读取他人工单。
     *
     * @param ticketNo 工单号，如 TKT-20261110-0001
     * @param userId   调用方用户 ID（来自 callerToken，不可由模型伪造）
     * @return 工单视图；工单不存在<b>或</b>不属于该用户时返回 null（两者不区分，避免泄露存在性）
     * @throws IllegalStateException 工单表/库未初始化时抛出，消息为 {@link #NOT_INITIALIZED_HINT}
     */
    TicketView find(String ticketNo, long userId) {
        // 归属过滤写在 SQL 的 WHERE 里：ticket_no 与 user_id 必须同时命中，杜绝「查到别人的工单」
        List<Map<String, Object>> rows = query(
                COLUMNS + "WHERE ticket_no=? AND user_id=? LIMIT 1", ticketNo, userId);
        // 查不到统一返回 null，由上层工具给出「不存在或不属于当前用户」的统一话术
        return rows.isEmpty() ? null : toView(rows.get(0));
    }

    /**
     * 当前用户名下工单列表（无需工单号）。
     *
     * <p>在 list_tickets 工具链路中被调用，服务「查我的工单 / 投诉进度怎么样了」这类
     * 未提供具体工单号的意图。
     *
     * @param userId 调用方用户 ID（来自 callerToken）
     * @return 工单列表，最多 {@link #LIST_LIMIT} 条，按创建时间倒序；无工单时返回空列表
     * @throws IllegalStateException 工单表/库未初始化时抛出，消息为 {@link #NOT_INITIALIZED_HINT}
     */
    List<TicketView> listFor(long userId) {
        // LIMIT 拼接的是编译期常量 LIST_LIMIT，不含用户输入，无注入风险；
        // 不用占位符是因为部分 MySQL 驱动对 LIMIT ? 的类型推断不稳定。
        List<Map<String, Object>> rows = query(
                COLUMNS + "WHERE user_id=? ORDER BY created_at DESC LIMIT " + LIST_LIMIT, userId);
        return rows.stream().map(TicketLookupService::toView).toList();
    }

    /**
     * 执行工单查询并把「库/表不存在」翻译为可执行提示。
     *
     * <p>为什么需要这层：演示环境常只跑本工程 Flyway（只建 order-service 库），
     * 此时 cs_ticket 不存在，原始异常是 "Table 'customer_service.cs_ticket' doesn't exist"，
     * 演示者无从判断是配置错了还是数据没初始化。这里只拦截两类「环境未就绪」错误码，
     * 其余异常（连接失败、权限不足、SQL 写错等）照常上抛，避免把真故障伪装成「未初始化」。
     *
     * @param sql    查询语句（列与条件由本类构造，不接受外部拼接）
     * @param params 预处理参数
     * @return 查询结果行
     * @throws IllegalStateException 命中「库/表不存在」错误码时抛出，消息为 {@link #NOT_INITIALIZED_HINT}
     */
    private List<Map<String, Object>> query(String sql, Object... params) {
        try {
            return csDb.queryForList(sql, params);
        } catch (DataAccessException e) {
            // Spring 会把 SQLException 包装成 DataAccessException，需要下钻到原始 SQLException 拿厂商错误码
            if (isNotInitialized(e)) {
                throw new IllegalStateException(NOT_INITIALIZED_HINT, e);
            }
            // 非「未初始化」错误不拦截：保留原始异常语义，让上层日志能定位真故障
            throw e;
        }
    }

    /**
     * 判断异常链中是否包含「表不存在」或「数据库不存在」的 MySQL 错误码。
     *
     * @param e Spring 数据访问异常
     * @return true 表示属于「演示数据未初始化」，应转换为友好提示
     */
    private static boolean isNotInitialized(DataAccessException e) {
        // 逐层下钻 cause 链：Spring 可能包了多层翻译器，最内层才是带 errorCode 的 SQLException
        for (Throwable t = e; t != null; t = t.getCause()) {
            // 防御 cause 自引用导致的死循环
            if (t.getCause() == t) {
                break;
            }
            if (t instanceof SQLException sqlEx) {
                int code = sqlEx.getErrorCode();
                if (code == MYSQL_ERR_NO_SUCH_TABLE || code == MYSQL_ERR_BAD_DB) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 把 JDBC 返回的列 Map 转换为工单视图对象。
     *
     * @param r 一行查询结果，键为数据库列名
     * @return 工单视图；时间字段格式化为 ISO 风格字符串，避免暴露 Timestamp 内部表示
     */
    private static TicketView toView(Map<String, Object> r) {
        return new TicketView(
                (String) r.get("ticket_no"),
                // user_id 为 BIGINT NOT NULL，驱动返回 Long；用 Number 兜底兼容 Integer
                ((Number) r.get("user_id")).longValue(),
                (String) r.get("order_no"),
                (String) r.get("type"),
                (String) r.get("title"),
                (String) r.get("content"),
                (String) r.get("status"),
                stringOf(r.get("created_at")),
                stringOf(r.get("updated_at")));
    }

    /**
     * 时间字段归一化为字符串。
     *
     * @param v 数据库返回的时间值，可能为 Timestamp、String 或 null
     * @return 格式化后的字符串；值为 null 时返回 null（order_no 等可空字段同理）
     */
    private static String stringOf(Object v) {
        // Timestamp 转 LocalDateTime 再 toString，得到 "2026-11-10 10:00:00" 风格，便于模型直接消费
        return v == null ? null : (v instanceof Timestamp t ? t.toLocalDateTime().toString() : String.valueOf(v));
    }
}

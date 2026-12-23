package com.example.manufacturing.workorder;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
public class WorkOrderRepository {

    private static final String SELECT_COLUMNS = """
            SELECT wo.id, wo.work_order_number, wo.product_id, p.product_code,
                   p.product_name, p.unit, wo.planned_quantity, wo.completed_quantity,
                   wo.required_completion_date, wo.created_by, wo.status, wo.created_at
            FROM work_orders wo
            JOIN products p ON p.id = wo.product_id
            """;

    private final JdbcTemplate jdbcTemplate;

    public WorkOrderRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public long insert(long productId, long plannedQuantity, LocalDate requiredCompletionDate,
                       String createdBy) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO work_orders
                        (work_order_number, product_id, planned_quantity, completed_quantity,
                         required_completion_date, created_by, status)
                    VALUES (?, ?, ?, 0, ?, ?, 'PENDING')
                    """, Statement.RETURN_GENERATED_KEYS);
            statement.setString(1, java.util.UUID.randomUUID().toString().replace("-", ""));
            statement.setLong(2, productId);
            statement.setLong(3, plannedQuantity);
            statement.setObject(4, requiredCompletionDate);
            statement.setString(5, createdBy);
            return statement;
        }, keyHolder);
        Map<String, Object> generatedKeys = keyHolder.getKeys();
        if (generatedKeys == null) {
            throw new IllegalStateException("数据库未返回工单主键");
        }
        Object generatedId = generatedKeys.entrySet().stream()
                .filter(entry -> "id".equalsIgnoreCase(entry.getKey()))
                .map(Map.Entry::getValue)
                .findFirst()
                .orElseGet(() -> generatedKeys.values().stream()
                        .filter(Number.class::isInstance)
                        .findFirst()
                        .orElse(null));
        if (!(generatedId instanceof Number number)) {
            throw new IllegalStateException("数据库未返回工单主键");
        }
        return number.longValue();
    }

    public void setWorkOrderNumber(long id, String workOrderNumber) {
        jdbcTemplate.update("UPDATE work_orders SET work_order_number = ? WHERE id = ?",
                workOrderNumber, id);
    }

    public Optional<WorkOrder> findById(long id) {
        List<WorkOrder> workOrders = jdbcTemplate.query(SELECT_COLUMNS + " WHERE wo.id = ?",
                (resultSet, rowNumber) -> mapWorkOrder(resultSet), id);
        return workOrders.stream().findFirst();
    }

    public List<WorkOrder> findPage(Long productId, WorkOrderStatus status, int limit, long offset) {
        StringBuilder sql = new StringBuilder(SELECT_COLUMNS).append(" WHERE 1 = 1");
        if (productId != null) {
            sql.append(" AND wo.product_id = ?");
        }
        if (status != null) {
            sql.append(" AND wo.status = ?");
        }
        sql.append(" ORDER BY wo.created_at DESC, wo.id DESC LIMIT ? OFFSET ?");
        return jdbcTemplate.query(sql.toString(), (resultSet, rowNumber) -> mapWorkOrder(resultSet),
                parameters(productId, status, limit, offset));
    }

    public long count(Long productId, WorkOrderStatus status) {
        StringBuilder sql = new StringBuilder("SELECT COUNT(*) FROM work_orders wo WHERE 1 = 1");
        if (productId != null) {
            sql.append(" AND wo.product_id = ?");
        }
        if (status != null) {
            sql.append(" AND wo.status = ?");
        }
        Long count = jdbcTemplate.queryForObject(sql.toString(), Long.class, filterParameters(productId, status));
        return count == null ? 0 : count;
    }

    public WorkOrderDashboard findDashboard(LocalDate currentDate) {
        DashboardCounts counts = jdbcTemplate.queryForObject("""
                SELECT COUNT(CASE WHEN status = 'PENDING' THEN 1 END) AS pending_count,
                       COUNT(CASE WHEN status = 'IN_PROGRESS' THEN 1 END) AS in_progress_count,
                       COUNT(CASE WHEN status = 'COMPLETED' THEN 1 END) AS completed_count,
                       COUNT(CASE WHEN status IN ('PENDING', 'IN_PROGRESS')
                                       AND required_completion_date < ? THEN 1 END) AS overdue_count
                FROM work_orders
                """, (resultSet, rowNumber) -> new DashboardCounts(
                resultSet.getLong("pending_count"), resultSet.getLong("in_progress_count"),
                resultSet.getLong("completed_count"), resultSet.getLong("overdue_count")), currentDate);

        List<WorkOrder> overdueWorkOrders = jdbcTemplate.query(SELECT_COLUMNS + """
                 WHERE wo.status IN ('PENDING', 'IN_PROGRESS')
                   AND wo.required_completion_date < ?
                 ORDER BY wo.required_completion_date ASC, wo.id ASC
                 LIMIT 10
                """, (resultSet, rowNumber) -> mapWorkOrder(resultSet), currentDate);

        return new WorkOrderDashboard(counts.pendingCount(), counts.inProgressCount(),
                counts.completedCount(), counts.overdueCount(), overdueWorkOrders);
    }

    public boolean start(long id) {
        return jdbcTemplate.update("""
                UPDATE work_orders
                SET status = 'IN_PROGRESS'
                WHERE id = ? AND status = 'PENDING'
                """, id) == 1;
    }

    public Optional<WorkOrderStatus> findStatus(long id) {
        List<WorkOrderStatus> statuses = jdbcTemplate.query("SELECT status FROM work_orders WHERE id = ?",
                (resultSet, rowNumber) -> WorkOrderStatus.valueOf(resultSet.getString("status")), id);
        return statuses.stream().findFirst();
    }

    public Optional<WorkOrderStatus> findStatusForUpdate(long id) {
        List<WorkOrderStatus> statuses = jdbcTemplate.query(
                "SELECT status FROM work_orders WHERE id = ? FOR UPDATE",
                (resultSet, rowNumber) -> WorkOrderStatus.valueOf(resultSet.getString("status")), id);
        return statuses.stream().findFirst();
    }

    public boolean hasStockReceipt(long workOrderId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM stock_receipts WHERE work_order_id = ?", Integer.class, workOrderId);
        return count != null && count > 0;
    }

    public void deleteReports(long workOrderId) {
        jdbcTemplate.update("DELETE FROM work_order_reports WHERE work_order_id = ?", workOrderId);
    }

    public boolean deleteWorkOrder(long workOrderId) {
        return jdbcTemplate.update("DELETE FROM work_orders WHERE id = ?", workOrderId) == 1;
    }

    public boolean addReport(long id, long quantity) {
        return jdbcTemplate.update("""
                UPDATE work_orders
                SET status = CASE WHEN completed_quantity + ? = planned_quantity
                                  THEN 'COMPLETED' ELSE status END,
                    completed_quantity = completed_quantity + ?
                WHERE id = ? AND status = 'IN_PROGRESS'
                  AND completed_quantity + ? <= planned_quantity
                """, quantity, quantity, id, quantity) == 1;
    }

    public long insertReport(long workOrderId, long quantity, String reportedBy) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO work_order_reports (work_order_id, report_quantity, reported_by)
                    VALUES (?, ?, ?)
                    """, Statement.RETURN_GENERATED_KEYS);
            statement.setLong(1, workOrderId);
            statement.setLong(2, quantity);
            statement.setString(3, reportedBy);
            return statement;
        }, keyHolder);
        Map<String, Object> generatedKeys = keyHolder.getKeys();
        Object generatedId = generatedKeys == null ? null : generatedKeys.entrySet().stream()
                .filter(entry -> "id".equalsIgnoreCase(entry.getKey()))
                .map(Map.Entry::getValue)
                .findFirst()
                .orElseGet(() -> generatedKeys.values().stream()
                        .filter(Number.class::isInstance)
                        .findFirst()
                        .orElse(null));
        if (!(generatedId instanceof Number number)) {
            throw new IllegalStateException("数据库未返回报工记录主键");
        }
        return number.longValue();
    }

    public List<WorkOrderReport> findReports(long workOrderId) {
        return jdbcTemplate.query("""
                SELECT id, work_order_id, report_quantity, reported_by, reported_at
                FROM work_order_reports
                WHERE work_order_id = ?
                ORDER BY reported_at ASC, id ASC
                """, (resultSet, rowNumber) -> new WorkOrderReport(
                resultSet.getLong("id"), resultSet.getLong("work_order_id"),
                resultSet.getLong("report_quantity"), resultSet.getString("reported_by"),
                resultSet.getTimestamp("reported_at").toLocalDateTime()), workOrderId);
    }

    public void increaseInventory(long productId, long quantity) {
        jdbcTemplate.update("""
                INSERT INTO product_inventory (product_id, quantity)
                VALUES (?, ?)
                ON DUPLICATE KEY UPDATE quantity = quantity + ?
                """, productId, quantity, quantity);
    }

    public void insertStockReceipt(long productId, long workOrderId, long quantity) {
        jdbcTemplate.update("""
                INSERT INTO stock_receipts (product_id, work_order_id, quantity)
                VALUES (?, ?, ?)
                """, productId, workOrderId, quantity);
    }

    public long findInventoryQuantity(long productId) {
        Long quantity = jdbcTemplate.queryForObject(
                "SELECT quantity FROM product_inventory WHERE product_id = ?", Long.class, productId);
        return quantity == null ? 0 : quantity;
    }

    public List<StockReceipt> findStockReceiptsByWorkOrder(long workOrderId) {
        return jdbcTemplate.query("""
                SELECT id, product_id, work_order_id, quantity, created_at
                FROM stock_receipts
                WHERE work_order_id = ?
                ORDER BY id
                """, (resultSet, rowNumber) -> new StockReceipt(
                resultSet.getLong("id"), resultSet.getLong("product_id"),
                resultSet.getLong("work_order_id"), resultSet.getLong("quantity"),
                resultSet.getTimestamp("created_at").toLocalDateTime()), workOrderId);
    }

    private Object[] parameters(Long productId, WorkOrderStatus status, int limit, long offset) {
        Object[] filters = filterParameters(productId, status);
        Object[] parameters = new Object[filters.length + 2];
        System.arraycopy(filters, 0, parameters, 0, filters.length);
        parameters[filters.length] = limit;
        parameters[filters.length + 1] = offset;
        return parameters;
    }

    private Object[] filterParameters(Long productId, WorkOrderStatus status) {
        if (productId != null && status != null) {
            return new Object[]{productId, status.name()};
        }
        if (productId != null) {
            return new Object[]{productId};
        }
        if (status != null) {
            return new Object[]{status.name()};
        }
        return new Object[0];
    }

    private WorkOrder mapWorkOrder(java.sql.ResultSet resultSet) throws java.sql.SQLException {
        return new WorkOrder(resultSet.getLong("id"), resultSet.getString("work_order_number"),
                resultSet.getLong("product_id"), resultSet.getString("product_code"),
                resultSet.getString("product_name"), resultSet.getString("unit"),
                resultSet.getLong("planned_quantity"), resultSet.getLong("completed_quantity"),
                resultSet.getObject("required_completion_date", LocalDate.class),
                resultSet.getString("created_by"),
                WorkOrderStatus.valueOf(resultSet.getString("status")),
                resultSet.getTimestamp("created_at").toLocalDateTime());
    }

    private record DashboardCounts(long pendingCount, long inProgressCount,
                                   long completedCount, long overdueCount) {
    }
}

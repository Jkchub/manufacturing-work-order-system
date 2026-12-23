package com.example.manufacturing.inventory;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public class InventoryRepository {

    private final JdbcTemplate jdbcTemplate;

    public InventoryRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<Inventory> findAll() {
        return jdbcTemplate.query("""
                SELECT p.id, p.product_code, p.product_name, p.unit,
                       COALESCE(i.quantity, 0) AS quantity, i.updated_at
                FROM products p
                LEFT JOIN product_inventory i ON i.product_id = p.id
                ORDER BY p.product_code, p.id
                """, (resultSet, rowNumber) -> new Inventory(
                resultSet.getLong("id"), resultSet.getString("product_code"),
                resultSet.getString("product_name"), resultSet.getString("unit"),
                resultSet.getLong("quantity"), resultSet.getTimestamp("updated_at") == null
                        ? null : resultSet.getTimestamp("updated_at").toLocalDateTime()));
    }

    public List<InventoryReceipt> findReceipts(long productId) {
        return jdbcTemplate.query("""
                SELECT sr.id, sr.product_id, p.product_code, p.product_name,
                       sr.work_order_id, wo.work_order_number, sr.quantity, sr.created_at
                FROM stock_receipts sr
                JOIN products p ON p.id = sr.product_id
                JOIN work_orders wo ON wo.id = sr.work_order_id
                WHERE sr.product_id = ?
                ORDER BY sr.created_at DESC, sr.id DESC
                """, (resultSet, rowNumber) -> new InventoryReceipt(
                resultSet.getLong("id"), resultSet.getLong("product_id"),
                resultSet.getString("product_code"), resultSet.getString("product_name"),
                resultSet.getLong("work_order_id"), resultSet.getString("work_order_number"),
                resultSet.getLong("quantity"), resultSet.getTimestamp("created_at").toLocalDateTime()),
                productId);
    }
}

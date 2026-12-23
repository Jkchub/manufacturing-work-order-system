package com.example.manufacturing.product;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.List;
import java.util.Optional;

@Repository
public class ProductRepository {

    private final JdbcTemplate jdbcTemplate;

    public ProductRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<Product> findAll() {
        return jdbcTemplate.query("""
                SELECT id, product_code, product_name, unit, enabled
                FROM products
                ORDER BY product_code_normalized
                """, (resultSet, rowNumber) -> new Product(
                resultSet.getLong("id"),
                resultSet.getString("product_code"),
                resultSet.getString("product_name"),
                resultSet.getString("unit"),
                resultSet.getBoolean("enabled")));
    }

    public Optional<Product> findById(long id) {
        List<Product> products = jdbcTemplate.query("""
                SELECT id, product_code, product_name, unit, enabled
                FROM products
                WHERE id = ?
                """, (resultSet, rowNumber) -> new Product(
                resultSet.getLong("id"),
                resultSet.getString("product_code"),
                resultSet.getString("product_name"),
                resultSet.getString("unit"),
                resultSet.getBoolean("enabled")), id);
        return products.stream().findFirst();
    }

    public Product insert(String code, String normalizedCode, String name, String unit, boolean enabled) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(connection -> {
            PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO products (product_code, product_code_normalized, product_name, unit, enabled)
                    VALUES (?, ?, ?, ?, ?)
                    """, Statement.RETURN_GENERATED_KEYS);
            statement.setString(1, code);
            statement.setString(2, normalizedCode);
            statement.setString(3, name);
            statement.setString(4, unit);
            statement.setBoolean(5, enabled);
            return statement;
        }, keyHolder);
        return new Product(keyHolder.getKey().longValue(), code, name, unit, enabled);
    }

    public void update(long id, String code, String normalizedCode,
                       String name, String unit, boolean enabled) {
        jdbcTemplate.update("""
                UPDATE products
                SET product_code = ?, product_code_normalized = ?, product_name = ?, unit = ?, enabled = ?
                WHERE id = ?
                """, code, normalizedCode, name, unit, enabled, id);
    }
}

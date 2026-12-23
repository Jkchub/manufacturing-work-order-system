package com.example.manufacturing.product;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(properties = {
        "app.auth.admin.username=mysql-test-admin",
        "app.auth.admin.password=mysql-test-admin-password",
        "app.auth.worker.username=mysql-test-worker",
        "app.auth.worker.password=mysql-test-worker-password"
})
@ActiveProfiles("local")
@EnabledIfEnvironmentVariable(named = "RUN_MYSQL_INTEGRATION_TESTS", matches = "true")
@Transactional
class MySqlProductIntegrationTest {

    @Autowired
    private ProductService productService;

    @Test
    void productCanBeCreatedListedUpdatedAndUniquelyConstrainedInMySql() {
        String code = "T3" + UUID.randomUUID().toString().replace("-", "");
        Product created = productService.create(new ProductRequest(code, "MySQL集成测试产品", "件", true));

        assertTrue(productService.findAll().stream()
                .anyMatch(product -> product.id().equals(created.id())));

        Product updated = productService.update(created.id(),
                new ProductRequest(code.toLowerCase(), "MySQL集成测试产品已更新", "箱", false));
        assertEquals("MySQL集成测试产品已更新", updated.name());
        assertEquals("箱", updated.unit());
        assertEquals(false, updated.enabled());

        ResponseStatusException duplicateException = assertThrows(ResponseStatusException.class,
                () -> productService.create(new ProductRequest(code.toUpperCase(), "重复产品", "件", true)));
        assertEquals(409, duplicateException.getStatusCode().value());
    }
}

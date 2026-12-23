package com.example.manufacturing.workorder;

import com.example.manufacturing.product.ProductRequest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:work-order-test;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "app.auth.admin.username=test-admin",
        "app.auth.admin.password=test-admin-password",
        "app.auth.worker.username=test-worker",
        "app.auth.worker.password=test-worker-password"
})
@AutoConfigureMockMvc
class WorkOrderControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private WorkOrderService workOrderService;

    @BeforeEach
    void clearData() {
        jdbcTemplate.update("DELETE FROM stock_receipts");
        jdbcTemplate.update("DELETE FROM product_inventory");
        jdbcTemplate.update("DELETE FROM work_order_reports");
        jdbcTemplate.update("DELETE FROM work_orders");
        jdbcTemplate.update("DELETE FROM products");
    }

    @Test
    void administratorCreatesAndBothRolesCanViewThenWorkerStarts() throws Exception {
        LoginSession admin = login("test-admin", "test-admin-password");
        long productId = createProduct(admin, true);
        long workOrderId = createWorkOrder(admin, productId, 12, LocalDate.now());

        mockMvc.perform(get("/api/work-orders").session(admin.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].workOrderNumber").isNotEmpty())
                .andExpect(jsonPath("$.items[0].plannedQuantity").value(12))
                .andExpect(jsonPath("$.items[0].completedQuantity").value(0))
                .andExpect(jsonPath("$.items[0].status").value("PENDING"));
        mockMvc.perform(post("/api/work-orders/{id}/start", workOrderId)
                        .session(admin.session()).header("X-CSRF-TOKEN", admin.token()))
                .andExpect(status().isForbidden());

        LoginSession worker = login("test-worker", "test-worker-password");
        mockMvc.perform(get("/api/work-orders/{id}", workOrderId).session(worker.session()))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/work-orders/{id}/start", workOrderId)
                        .session(worker.session()).header("X-CSRF-TOKEN", worker.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"));
        mockMvc.perform(post("/api/work-orders/{id}/start", workOrderId)
                        .session(worker.session()).header("X-CSRF-TOKEN", worker.token()))
                .andExpect(status().isConflict());
    }

    @Test
    void deleteWorkOrderRequiresAdministratorAndDeletesPendingWorkOrder() throws Exception {
        MvcResult csrfResult = mockMvc.perform(get("/api/auth/csrf"))
                .andExpect(status().isOk()).andReturn();
        JsonNode csrfBody = objectMapper.readTree(csrfResult.getResponse().getContentAsString());
        MockHttpSession anonymousSession = (MockHttpSession) csrfResult.getRequest().getSession(false);
        mockMvc.perform(delete("/api/work-orders/1").session(anonymousSession)
                        .header("X-CSRF-TOKEN", csrfBody.get("token").asText()))
                .andExpect(status().isUnauthorized());

        LoginSession admin = login("test-admin", "test-admin-password");
        long productId = createProduct(admin, true);
        long workOrderId = createWorkOrder(admin, productId, 3, LocalDate.now());
        LoginSession worker = login("test-worker", "test-worker-password");

        mockMvc.perform(delete("/api/work-orders/{id}", workOrderId)
                        .session(worker.session()).header("X-CSRF-TOKEN", worker.token()))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/work-orders/{id}", workOrderId)
                        .session(admin.session()).header("X-CSRF-TOKEN", admin.token()))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/work-orders/{id}", workOrderId).session(admin.session()))
                .andExpect(status().isNotFound());
    }

    @Test
    void deletingInProgressWorkOrderAlsoDeletesItsReports() throws Exception {
        LoginSession admin = login("test-admin", "test-admin-password");
        long productId = createProduct(admin, true);
        long workOrderId = createWorkOrder(admin, productId, 5, LocalDate.now());
        LoginSession worker = login("test-worker", "test-worker-password");

        mockMvc.perform(post("/api/work-orders/{id}/start", workOrderId)
                        .session(worker.session()).header("X-CSRF-TOKEN", worker.token()))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/work-orders/{id}/reports", workOrderId)
                        .session(worker.session()).header("X-CSRF-TOKEN", worker.token())
                        .contentType("application/json").content("{\"quantity\":2}"))
                .andExpect(status().isOk());

        mockMvc.perform(delete("/api/work-orders/{id}", workOrderId)
                        .session(admin.session()).header("X-CSRF-TOKEN", admin.token()))
                .andExpect(status().isNoContent());
        org.junit.jupiter.api.Assertions.assertEquals(0,
                jdbcTemplate.queryForObject("SELECT COUNT(*) FROM work_order_reports WHERE work_order_id = ?",
                        Integer.class, workOrderId));
        org.junit.jupiter.api.Assertions.assertEquals(0,
                jdbcTemplate.queryForObject("SELECT COUNT(*) FROM work_orders WHERE id = ?",
                        Integer.class, workOrderId));
    }

    @Test
    void completedWorkOrderCannotBeDeletedAndInventoryRemainsUnchanged() throws Exception {
        LoginSession admin = login("test-admin", "test-admin-password");
        long productId = createProduct(admin, true);
        long workOrderId = createWorkOrder(admin, productId, 3, LocalDate.now());
        LoginSession worker = login("test-worker", "test-worker-password");

        mockMvc.perform(post("/api/work-orders/{id}/start", workOrderId)
                        .session(worker.session()).header("X-CSRF-TOKEN", worker.token()))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/work-orders/{id}/reports", workOrderId)
                        .session(worker.session()).header("X-CSRF-TOKEN", worker.token())
                        .contentType("application/json").content("{\"quantity\":3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        mockMvc.perform(delete("/api/work-orders/{id}", workOrderId)
                        .session(admin.session()).header("X-CSRF-TOKEN", admin.token()))
                .andExpect(status().isConflict());
        org.junit.jupiter.api.Assertions.assertEquals(3,
                jdbcTemplate.queryForObject("SELECT quantity FROM product_inventory WHERE product_id = ?",
                        Long.class, productId));
        org.junit.jupiter.api.Assertions.assertEquals(1,
                jdbcTemplate.queryForObject("SELECT COUNT(*) FROM stock_receipts WHERE work_order_id = ?",
                        Integer.class, workOrderId));
    }

    @Test
    void deleteWorkOrderValidatesIdentifierAndExistence() throws Exception {
        LoginSession admin = login("test-admin", "test-admin-password");

        mockMvc.perform(delete("/api/work-orders/0")
                        .session(admin.session()).header("X-CSRF-TOKEN", admin.token()))
                .andExpect(status().isBadRequest());
        mockMvc.perform(delete("/api/work-orders/999999")
                        .session(admin.session()).header("X-CSRF-TOKEN", admin.token()))
                .andExpect(status().isNotFound());
    }

    @Test
    void dashboardRequiresAuthenticationAndReturnsZeroCountsForBothRoles() throws Exception {
        mockMvc.perform(get("/api/work-orders/dashboard"))
                .andExpect(status().isUnauthorized());

        LoginSession admin = login("test-admin", "test-admin-password");
        mockMvc.perform(get("/api/work-orders/dashboard").session(admin.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pendingCount").value(0))
                .andExpect(jsonPath("$.inProgressCount").value(0))
                .andExpect(jsonPath("$.completedCount").value(0))
                .andExpect(jsonPath("$.overdueCount").value(0))
                .andExpect(jsonPath("$.overdueWorkOrders.length()").value(0));

        LoginSession worker = login("test-worker", "test-worker-password");
        mockMvc.perform(get("/api/work-orders/dashboard").session(worker.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.overdueCount").value(0));
    }

    @Test
    void dashboardCountsStatusesAndOnlyIncludesUnfinishedOrdersDueBeforeToday() throws Exception {
        LoginSession admin = login("test-admin", "test-admin-password");
        long productId = createProduct(admin, true);
        LocalDate today = LocalDate.now();
        long overduePendingId = createWorkOrder(admin, productId, 2, today);
        createWorkOrder(admin, productId, 2, today);
        long overdueInProgressId = createWorkOrder(admin, productId, 2, today);
        long overdueCompletedId = createWorkOrder(admin, productId, 2, today);
        long futurePendingId = createWorkOrder(admin, productId, 2, today);
        LoginSession worker = login("test-worker", "test-worker-password");

        jdbcTemplate.update("UPDATE work_orders SET required_completion_date = ? WHERE id = ?",
                today.minusDays(1), overduePendingId);
        jdbcTemplate.update("UPDATE work_orders SET required_completion_date = ? WHERE id = ?",
                today.minusDays(1), overdueInProgressId);
        jdbcTemplate.update("UPDATE work_orders SET required_completion_date = ? WHERE id = ?",
                today.minusDays(1), overdueCompletedId);
        jdbcTemplate.update("UPDATE work_orders SET required_completion_date = ? WHERE id = ?",
                today.plusDays(1), futurePendingId);

        workOrderService.start(overdueInProgressId);
        workOrderService.start(overdueCompletedId);
        workOrderService.report(overdueCompletedId, new WorkOrderReportRequest(
                java.math.BigDecimal.valueOf(2)), "test-worker");

        mockMvc.perform(get("/api/work-orders/dashboard").session(admin.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pendingCount").value(3))
                .andExpect(jsonPath("$.inProgressCount").value(1))
                .andExpect(jsonPath("$.completedCount").value(1))
                .andExpect(jsonPath("$.overdueCount").value(2))
                .andExpect(jsonPath("$.overdueWorkOrders.length()").value(2))
                .andExpect(jsonPath("$.overdueWorkOrders[0].id").value(overduePendingId))
                .andExpect(jsonPath("$.overdueWorkOrders[1].id").value(overdueInProgressId));

        mockMvc.perform(get("/api/work-orders/dashboard").session(worker.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pendingCount").value(3))
                .andExpect(jsonPath("$.overdueCount").value(2));
    }

    @Test
    void dashboardOverdueListIsLimitedToTenAndSortedByRequiredDate() throws Exception {
        LoginSession admin = login("test-admin", "test-admin-password");
        long productId = createProduct(admin, true);
        LocalDate today = LocalDate.now();
        long[] workOrderIds = new long[12];
        for (int index = 0; index < workOrderIds.length; index++) {
            workOrderIds[index] = createWorkOrder(admin, productId, 1, today);
            jdbcTemplate.update("UPDATE work_orders SET required_completion_date = ? WHERE id = ?",
                    today.minusDays(index + 1L), workOrderIds[index]);
        }

        mockMvc.perform(get("/api/work-orders/dashboard").session(admin.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pendingCount").value(12))
                .andExpect(jsonPath("$.overdueCount").value(12))
                .andExpect(jsonPath("$.overdueWorkOrders.length()").value(10))
                .andExpect(jsonPath("$.overdueWorkOrders[0].id").value(workOrderIds[11]))
                .andExpect(jsonPath("$.overdueWorkOrders[9].id").value(workOrderIds[2]));
    }

    @Test
    void invalidQuantityDateAndDisabledProductAreRejected() throws Exception {
        LoginSession admin = login("test-admin", "test-admin-password");
        long enabledProductId = createProduct(admin, true);
        long disabledProductId = createProduct(admin, false);

        createWorkOrderRequest(admin, enabledProductId, 0, LocalDate.now())
                .andExpect(status().isBadRequest());
        createWorkOrderRequest(admin, enabledProductId, 1, LocalDate.now().minusDays(1))
                .andExpect(status().isBadRequest());
        createWorkOrderRequest(admin, disabledProductId, 1, LocalDate.now())
                .andExpect(status().isBadRequest());
        createWorkOrderRequest(admin, enabledProductId, 1.5, LocalDate.now())
                .andExpect(status().isBadRequest());
        createWorkOrderRequest(admin, enabledProductId, Long.MAX_VALUE, LocalDate.now())
                .andExpect(status().isOk());
        org.junit.jupiter.api.Assertions.assertEquals(1,
                jdbcTemplate.queryForObject("SELECT COUNT(*) FROM work_orders", Integer.class));
    }

    @Test
    void workerCannotCreateAndListSupportsStatusFilterAndPagination() throws Exception {
        LoginSession admin = login("test-admin", "test-admin-password");
        long productId = createProduct(admin, true);
        long earlierWorkOrderId = createWorkOrder(admin, productId, 1, LocalDate.now());
        long laterWorkOrderId = createWorkOrder(admin, productId, 2, LocalDate.now());
        LoginSession worker = login("test-worker", "test-worker-password");

        mockMvc.perform(post("/api/work-orders")
                        .session(worker.session()).header("X-CSRF-TOKEN", worker.token())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsBytes(new WorkOrderCreateRequest(
                                productId, java.math.BigDecimal.valueOf(3), LocalDate.now()))))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/work-orders?page=0&size=1&status=PENDING&productId=" + productId)
                        .session(worker.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.totalPages").value(2));
        mockMvc.perform(get("/api/work-orders").session(worker.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(laterWorkOrderId))
                .andExpect(jsonPath("$.items[1].id").value(earlierWorkOrderId));
    }

    @Test
    void workerCanReportPositiveIntegerQuantityAndReportsAreRecorded() throws Exception {
        LoginSession admin = login("test-admin", "test-admin-password");
        long productId = createProduct(admin, true);
        long workOrderId = createWorkOrder(admin, productId, 12, LocalDate.now());
        LoginSession worker = login("test-worker", "test-worker-password");

        mockMvc.perform(post("/api/work-orders/{id}/start", workOrderId)
                        .session(worker.session()).header("X-CSRF-TOKEN", worker.token()))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/work-orders/{id}/reports", workOrderId)
                        .session(worker.session()).header("X-CSRF-TOKEN", worker.token())
                        .contentType("application/json").content("{\"quantity\":5}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completedQuantity").value(5))
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"));
        mockMvc.perform(get("/api/work-orders/{id}/reports", workOrderId)
                        .session(worker.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].quantity").value(5))
                .andExpect(jsonPath("$[0].reportedBy").value("test-worker"));
    }

    @Test
    void reportResponseSucceedsAfterPersistingReportRecord() throws Exception {
        LoginSession admin = login("test-admin", "test-admin-password");
        long productId = createProduct(admin, true);
        long workOrderId = createWorkOrder(admin, productId, 12, LocalDate.now());
        LoginSession worker = login("test-worker", "test-worker-password");

        mockMvc.perform(post("/api/work-orders/{id}/start", workOrderId)
                        .session(worker.session()).header("X-CSRF-TOKEN", worker.token()))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/work-orders/{id}/reports", workOrderId)
                        .session(worker.session()).header("X-CSRF-TOKEN", worker.token())
                        .contentType("application/json").content("{\"quantity\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completedQuantity").value(1));
        org.junit.jupiter.api.Assertions.assertEquals(1,
                jdbcTemplate.queryForObject("SELECT COUNT(*) FROM work_order_reports WHERE work_order_id = ?",
                        Integer.class, workOrderId));
    }

    @Test
    void reportRequiresInProgressWorkOrderAndPositiveIntegerQuantity() throws Exception {
        LoginSession admin = login("test-admin", "test-admin-password");
        long productId = createProduct(admin, true);
        long workOrderId = createWorkOrder(admin, productId, 12, LocalDate.now());
        LoginSession worker = login("test-worker", "test-worker-password");

        mockMvc.perform(post("/api/work-orders/{id}/reports", workOrderId)
                        .session(worker.session()).header("X-CSRF-TOKEN", worker.token())
                        .contentType("application/json").content("{\"quantity\":1}"))
                .andExpect(status().isConflict());
        mockMvc.perform(post("/api/work-orders/{id}/start", workOrderId)
                        .session(worker.session()).header("X-CSRF-TOKEN", worker.token()))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/work-orders/{id}/reports", workOrderId)
                        .session(worker.session()).header("X-CSRF-TOKEN", worker.token())
                        .contentType("application/json").content("{\"quantity\":0}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/work-orders/{id}/reports", workOrderId)
                        .session(worker.session()).header("X-CSRF-TOKEN", worker.token())
                        .contentType("application/json").content("{\"quantity\":1.5}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void reportCompletingPlannedQuantityAutomaticallyCompletesWorkOrder() throws Exception {
        LoginSession admin = login("test-admin", "test-admin-password");
        long productId = createProduct(admin, true);
        long workOrderId = createWorkOrder(admin, productId, 12, LocalDate.now());
        LoginSession worker = login("test-worker", "test-worker-password");

        mockMvc.perform(post("/api/work-orders/{id}/start", workOrderId)
                        .session(worker.session()).header("X-CSRF-TOKEN", worker.token()))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/work-orders/{id}/reports", workOrderId)
                        .session(worker.session()).header("X-CSRF-TOKEN", worker.token())
                        .contentType("application/json").content("{\"quantity\":12}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completedQuantity").value(12))
                .andExpect(jsonPath("$.status").value("COMPLETED"));
        mockMvc.perform(post("/api/work-orders/{id}/reports", workOrderId)
                        .session(worker.session()).header("X-CSRF-TOKEN", worker.token())
                        .contentType("application/json").content("{\"quantity\":1}"))
                .andExpect(status().isConflict());
        mockMvc.perform(get("/api/work-orders/{id}/reports", workOrderId)
                        .session(worker.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].quantity").value(12));
    }

    @Test
    void reportOverPlannedQuantityDoesNotChangeWorkOrder() throws Exception {
        LoginSession admin = login("test-admin", "test-admin-password");
        long productId = createProduct(admin, true);
        long workOrderId = createWorkOrder(admin, productId, 12, LocalDate.now());
        LoginSession worker = login("test-worker", "test-worker-password");

        mockMvc.perform(post("/api/work-orders/{id}/start", workOrderId)
                        .session(worker.session()).header("X-CSRF-TOKEN", worker.token()))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/work-orders/{id}/reports", workOrderId)
                        .session(worker.session()).header("X-CSRF-TOKEN", worker.token())
                        .contentType("application/json").content("{\"quantity\":13}"))
                .andExpect(status().isConflict());
        mockMvc.perform(get("/api/work-orders/{id}", workOrderId).session(worker.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completedQuantity").value(0))
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"));
    }

    @Test
    void completingReportAddsInventoryAndOneWorkOrderReceipt() throws Exception {
        LoginSession admin = login("test-admin", "test-admin-password");
        long productId = createProduct(admin, true);
        long workOrderId = createWorkOrder(admin, productId, 12, LocalDate.now());
        LoginSession worker = login("test-worker", "test-worker-password");

        mockMvc.perform(post("/api/work-orders/{id}/start", workOrderId)
                        .session(worker.session()).header("X-CSRF-TOKEN", worker.token()))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/work-orders/{id}/reports", workOrderId)
                        .session(worker.session()).header("X-CSRF-TOKEN", worker.token())
                        .contentType("application/json").content("{\"quantity\":12}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        org.junit.jupiter.api.Assertions.assertEquals(12,
                jdbcTemplate.queryForObject("SELECT quantity FROM product_inventory WHERE product_id = ?",
                        Long.class, productId));
        org.junit.jupiter.api.Assertions.assertEquals(1,
                jdbcTemplate.queryForObject("SELECT COUNT(*) FROM stock_receipts WHERE work_order_id = ?",
                        Integer.class, workOrderId));
        org.junit.jupiter.api.Assertions.assertEquals(12,
                jdbcTemplate.queryForObject("SELECT quantity FROM stock_receipts WHERE work_order_id = ?",
                        Long.class, workOrderId));
    }

    @Test
    void completedWorkOrderCannotCreateSecondReceipt() throws Exception {
        LoginSession admin = login("test-admin", "test-admin-password");
        long productId = createProduct(admin, true);
        long workOrderId = createWorkOrder(admin, productId, 12, LocalDate.now());
        LoginSession worker = login("test-worker", "test-worker-password");

        mockMvc.perform(post("/api/work-orders/{id}/start", workOrderId)
                        .session(worker.session()).header("X-CSRF-TOKEN", worker.token()))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/work-orders/{id}/reports", workOrderId)
                        .session(worker.session()).header("X-CSRF-TOKEN", worker.token())
                        .contentType("application/json").content("{\"quantity\":12}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/work-orders/{id}/reports", workOrderId)
                        .session(worker.session()).header("X-CSRF-TOKEN", worker.token())
                        .contentType("application/json").content("{\"quantity\":1}"))
                .andExpect(status().isConflict());

        org.junit.jupiter.api.Assertions.assertEquals(12,
                jdbcTemplate.queryForObject("SELECT quantity FROM product_inventory WHERE product_id = ?",
                        Long.class, productId));
        org.junit.jupiter.api.Assertions.assertEquals(1,
                jdbcTemplate.queryForObject("SELECT COUNT(*) FROM stock_receipts WHERE work_order_id = ?",
                        Integer.class, workOrderId));
    }

    @Test
    void concurrentReportsCannotExceedPlannedQuantityOrDuplicateReceipt() throws Exception {
        LoginSession admin = login("test-admin", "test-admin-password");
        long productId = createProduct(admin, true);
        long workOrderId = createWorkOrder(admin, productId, 12, LocalDate.now());
        LoginSession worker = login("test-worker", "test-worker-password");

        mockMvc.perform(post("/api/work-orders/{id}/start", workOrderId)
                        .session(worker.session()).header("X-CSRF-TOKEN", worker.token()))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/work-orders/{id}/reports", workOrderId)
                        .session(worker.session()).header("X-CSRF-TOKEN", worker.token())
                        .contentType("application/json").content("{\"quantity\":5}"))
                .andExpect(status().isOk());

        int threadCount = 2;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch ready = new CountDownLatch(threadCount);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<Boolean> first = submitConcurrentReport(executor, ready, start, workOrderId, "worker-a");
            Future<Boolean> second = submitConcurrentReport(executor, ready, start, workOrderId, "worker-b");
            ready.await();
            start.countDown();

            org.junit.jupiter.api.Assertions.assertTrue(first.get() ^ second.get());
        } finally {
            executor.shutdownNow();
        }

        org.junit.jupiter.api.Assertions.assertEquals(12,
                jdbcTemplate.queryForObject("SELECT completed_quantity FROM work_orders WHERE id = ?",
                        Long.class, workOrderId));
        org.junit.jupiter.api.Assertions.assertEquals(12,
                jdbcTemplate.queryForObject("SELECT SUM(report_quantity) FROM work_order_reports WHERE work_order_id = ?",
                        Long.class, workOrderId));
        org.junit.jupiter.api.Assertions.assertEquals(1,
                jdbcTemplate.queryForObject("SELECT COUNT(*) FROM stock_receipts WHERE work_order_id = ?",
                        Integer.class, workOrderId));
        org.junit.jupiter.api.Assertions.assertEquals(12,
                jdbcTemplate.queryForObject("SELECT quantity FROM product_inventory WHERE product_id = ?",
                        Long.class, productId));
    }

    private Future<Boolean> submitConcurrentReport(ExecutorService executor,
                                                    CountDownLatch ready,
                                                    CountDownLatch start,
                                                    long workOrderId,
                                                    String reportedBy) {
        return executor.submit(() -> {
            ready.countDown();
            start.await();
            try {
                workOrderService.report(workOrderId, new WorkOrderReportRequest(java.math.BigDecimal.valueOf(7)),
                        reportedBy);
                return true;
            } catch (org.springframework.web.server.ResponseStatusException exception) {
                return false;
            }
        });
    }

    @Test
    void administratorCannotReport() throws Exception {
        LoginSession admin = login("test-admin", "test-admin-password");
        long productId = createProduct(admin, true);
        long workOrderId = createWorkOrder(admin, productId, 12, LocalDate.now());

        mockMvc.perform(post("/api/work-orders/{id}/reports", workOrderId)
                        .session(admin.session()).header("X-CSRF-TOKEN", admin.token())
                        .contentType("application/json").content("{\"quantity\":1}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void administratorCanViewInventoryAndReceiptSource() throws Exception {
        LoginSession admin = login("test-admin", "test-admin-password");
        long productId = createProduct(admin, true);
        long workOrderId = createWorkOrder(admin, productId, 12, LocalDate.now());
        LoginSession worker = login("test-worker", "test-worker-password");

        mockMvc.perform(post("/api/work-orders/{id}/start", workOrderId)
                        .session(worker.session()).header("X-CSRF-TOKEN", worker.token()))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/work-orders/{id}/reports", workOrderId)
                        .session(worker.session()).header("X-CSRF-TOKEN", worker.token())
                        .contentType("application/json").content("{\"quantity\":12}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/admin/inventory").session(admin.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].productId").value(productId))
                .andExpect(jsonPath("$[0].quantity").value(12));
        mockMvc.perform(get("/api/admin/inventory/{productId}/receipts", productId)
                        .session(admin.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].workOrderId").value(workOrderId))
                .andExpect(jsonPath("$[0].workOrderNumber").isNotEmpty())
                .andExpect(jsonPath("$[0].quantity").value(12));
    }

    @Test
    void inventoryListIncludesProductWithZeroBalanceAndWorkerCannotViewIt() throws Exception {
        LoginSession admin = login("test-admin", "test-admin-password");
        long productId = createProduct(admin, true);
        LoginSession worker = login("test-worker", "test-worker-password");

        mockMvc.perform(get("/api/admin/inventory").session(admin.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].productId").value(productId))
                .andExpect(jsonPath("$[0].quantity").value(0));
        mockMvc.perform(get("/api/admin/inventory").session(worker.session()))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/inventory/{productId}/receipts", productId)
                        .session(worker.session()))
                .andExpect(status().isForbidden());
    }

    private long createProduct(LoginSession session, boolean enabled) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/admin/products")
                        .session(session.session()).header("X-CSRF-TOKEN", session.token())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsBytes(
                                new ProductRequest("P-" + System.nanoTime(), "测试产品", "件", enabled))))
                .andExpect(status().isOk()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    }

    private long createWorkOrder(LoginSession session, long productId, long quantity,
                                 LocalDate requiredDate) throws Exception {
        MvcResult result = createWorkOrderRequest(session, productId, quantity, requiredDate)
                .andExpect(status().isOk()).andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    }

    private org.springframework.test.web.servlet.ResultActions createWorkOrderRequest(
            LoginSession session, long productId, Number quantity, LocalDate requiredDate) throws Exception {
        String body = "{\"productId\":" + productId + ",\"plannedQuantity\":" + quantity
                + ",\"requiredCompletionDate\":\"" + requiredDate + "\"}";
        return mockMvc.perform(post("/api/work-orders")
                .session(session.session()).header("X-CSRF-TOKEN", session.token())
                .contentType("application/json").content(body));
    }

    private LoginSession login(String username, String password) throws Exception {
        MvcResult csrfResult = mockMvc.perform(get("/api/auth/csrf")).andExpect(status().isOk()).andReturn();
        JsonNode csrfBody = objectMapper.readTree(csrfResult.getResponse().getContentAsString());
        MockHttpSession session = (MockHttpSession) csrfResult.getRequest().getSession(false);
        String token = csrfBody.get("token").asText();
        MvcResult loginResult = mockMvc.perform(post("/api/auth/login").session(session)
                        .header("X-CSRF-TOKEN", token).contentType("application/json")
                        .content(objectMapper.writeValueAsBytes(new LoginRequest(username, password))))
                .andExpect(status().isOk()).andReturn();
        return new LoginSession((MockHttpSession) loginResult.getRequest().getSession(false), token);
    }

    private record LoginRequest(String username, String password) {
    }

    private record LoginSession(MockHttpSession session, String token) {
    }
}

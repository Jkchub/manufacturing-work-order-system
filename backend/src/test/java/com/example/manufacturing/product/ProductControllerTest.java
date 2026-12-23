package com.example.manufacturing.product;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:product-test;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "app.auth.admin.username=test-admin",
        "app.auth.admin.password=test-admin-password",
        "app.auth.worker.username=test-worker",
        "app.auth.worker.password=test-worker-password"
})
@AutoConfigureMockMvc
class ProductControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @BeforeEach
    void clearProducts() {
        jdbcTemplate.update("DELETE FROM products");
    }

    @Test
    void administratorCanCreateUpdateAndListProducts() throws Exception {
        LoginSession session = login("test-admin", "test-admin-password");

        MvcResult createResult = mockMvc.perform(post("/api/admin/products")
                        .session(session.session())
                        .header("X-CSRF-TOKEN", session.token())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsBytes(
                                new ProductRequest(" P-01 ", "产品一", "件", true))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("P-01"))
                .andReturn();
        long productId = objectMapper.readTree(createResult.getResponse().getContentAsString())
                .get("id").asLong();

        mockMvc.perform(put("/api/admin/products/{id}", productId)
                        .session(session.session())
                        .header("X-CSRF-TOKEN", session.token())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsBytes(
                                new ProductRequest("p-01", "产品一新版", "箱", false))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false));

        mockMvc.perform(get("/api/admin/products").session(session.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("产品一新版"))
                .andExpect(jsonPath("$[0].unit").value("箱"));
    }

    @Test
    void duplicateCodeIsRejectedIgnoringCase() throws Exception {
        LoginSession session = login("test-admin", "test-admin-password");
        createProduct(session, "Ab-01");

        mockMvc.perform(post("/api/admin/products")
                        .session(session.session())
                        .header("X-CSRF-TOKEN", session.token())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsBytes(
                                new ProductRequest(" ab-01 ", "另一产品", "件", true))))
                .andExpect(status().isConflict());
    }

    @Test
    void invalidFieldsAndMissingProductAreRejected() throws Exception {
        LoginSession session = login("test-admin", "test-admin-password");

        mockMvc.perform(post("/api/admin/products")
                        .session(session.session())
                        .header("X-CSRF-TOKEN", session.token())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsBytes(
                                new ProductRequest("P-01", " ", "件", true))))
                .andExpect(status().isBadRequest());

        mockMvc.perform(put("/api/admin/products/999")
                        .session(session.session())
                        .header("X-CSRF-TOKEN", session.token())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsBytes(
                                new ProductRequest("P-01", "产品", "件", true))))
                .andExpect(status().isNotFound());
    }

    @Test
    void workerAndAnonymousUserCannotManageProducts() throws Exception {
        LoginSession workerSession = login("test-worker", "test-worker-password");

        mockMvc.perform(get("/api/admin/products").session(workerSession.session()))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/admin/products"))
                .andExpect(status().isUnauthorized());
    }

    private void createProduct(LoginSession session, String code) throws Exception {
        mockMvc.perform(post("/api/admin/products")
                        .session(session.session())
                        .header("X-CSRF-TOKEN", session.token())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsBytes(new ProductRequest(code, "产品", "件", true))))
                .andExpect(status().isOk());
    }

    private LoginSession login(String username, String password) throws Exception {
        MvcResult csrfResult = mockMvc.perform(get("/api/auth/csrf"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode csrfBody = objectMapper.readTree(csrfResult.getResponse().getContentAsString());
        MockHttpSession session = (MockHttpSession) csrfResult.getRequest().getSession(false);
        String token = csrfBody.get("token").asText();
        MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                        .session(session)
                        .header("X-CSRF-TOKEN", token)
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsBytes(new LoginRequest(username, password))))
                .andExpect(status().isOk())
                .andReturn();
        return new LoginSession((MockHttpSession) loginResult.getRequest().getSession(false), token);
    }

    private record LoginRequest(String username, String password) {
    }

    private record LoginSession(MockHttpSession session, String token) {
    }
}

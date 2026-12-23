package com.example.manufacturing;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:auth-test;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "app.auth.admin.username=test-admin",
        "app.auth.admin.password=test-admin-password",
        "app.auth.worker.username=test-worker",
        "app.auth.worker.password=test-worker-password"
})
@AutoConfigureMockMvc
class AuthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void loginCreatesSessionAndReturnsCurrentUser() throws Exception {
        LoginSession loginSession = login("test-admin", "test-admin-password");

        mockMvc.perform(get("/api/auth/me").session(loginSession.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("test-admin"))
                .andExpect(jsonPath("$.roles[0]").value("ADMIN"));
    }

    @Test
    void invalidPasswordIsRejected() throws Exception {
        LoginSession loginSession = csrfSession();

        mockMvc.perform(post("/api/auth/login")
                        .session(loginSession.session())
                        .header("X-CSRF-TOKEN", loginSession.token())
                        .contentType("application/json")
                        .content("{\"username\":\"test-admin\",\"password\":\"wrong\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void workerCannotAccessAdminPath() throws Exception {
        LoginSession loginSession = login("test-worker", "test-worker-password");

        mockMvc.perform(get("/api/admin/probe").session(loginSession.session()))
                .andExpect(status().isForbidden());
    }

    @Test
    void unauthenticatedRequestIsRejected() throws Exception {
        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void loginWithoutCsrfTokenIsRejected() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType("application/json")
                        .content("{\"username\":\"test-admin\",\"password\":\"test-admin-password\"}"))
                .andExpect(status().is4xxClientError());
    }

    @Test
    void logoutInvalidatesSession() throws Exception {
        LoginSession loginSession = login("test-admin", "test-admin-password");

        mockMvc.perform(post("/api/auth/logout")
                        .session(loginSession.session())
                        .header("X-CSRF-TOKEN", loginSession.token()))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/auth/me").session(loginSession.session()))
                .andExpect(status().isUnauthorized());
    }

    private LoginSession login(String username, String password) throws Exception {
        LoginSession loginSession = csrfSession();
        MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                        .session(loginSession.session())
                        .header("X-CSRF-TOKEN", loginSession.token())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsBytes(new LoginRequest(username, password))))
                .andExpect(status().isOk())
                .andReturn();
        return new LoginSession((MockHttpSession) loginResult.getRequest().getSession(false), loginSession.token());
    }

    private LoginSession csrfSession() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/auth/csrf"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        return new LoginSession((MockHttpSession) result.getRequest().getSession(false),
                body.get("token").asText());
    }

    private record LoginRequest(String username, String password) {
    }

    private record LoginSession(MockHttpSession session, String token) {
    }
}

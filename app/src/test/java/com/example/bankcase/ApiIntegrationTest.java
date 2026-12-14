package com.example.bankcase;

import com.example.bankcase.config.BankCaseManagementApplication;
import com.example.bankcase.domain.CaseNumber;
import com.example.bankcase.persistence.CaseJpa;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(classes = BankCaseManagementApplication.class, properties = {
        // Test-only accounts: hashes of the test passwords below, not the real dev passwords.
        "app.dev-users.accounts[0].username=nargiz",
        "app.dev-users.accounts[0].password-hash={bcrypt}$2a$10$McuFFkofw2eICwaxoF1e0eo97y18VbTJkUBhr4JX3l/JG1BR7SrWy",
        "app.dev-users.accounts[0].role=OFFICER",
        "app.dev-users.accounts[1].username=asiya",
        "app.dev-users.accounts[1].password-hash={bcrypt}$2a$10$y7UrHxByzVFoz8FNY2TsD.y3nhNugjyRZh6pMqiuD.jZjkgluDgVG",
        "app.dev-users.accounts[1].role=SUPERVISOR"})
@AutoConfigureMockMvc
class ApiIntegrationTest {

    private static final String OFFICER_PASSWORD = "test-officer-pass";
    private static final String SUPERVISOR_PASSWORD = "test-supervisor-pass";

    private static final String CASES = "/api/v1/bank-cases";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private CaseJpa cases;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void empty() {
        jdbc.update("DELETE FROM bank_case");
    }

    private String login(String username, String password) throws Exception {
        String body = mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(body, "$.accessToken");
    }

    private String officer() throws Exception {
        return login("nargiz", OFFICER_PASSWORD);
    }

    private String supervisor() throws Exception {
        return login("asiya", SUPERVISOR_PASSWORD);
    }

    private String create(String token, String key) throws Exception {
        String body = mvc.perform(post(CASES).header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"businessKey\":\"" + key + "\",\"title\":\"Card blocked\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private String statusInTable(String id) {
        return jdbc.queryForObject("SELECT status FROM bank_case WHERE id = ?::uuid", String.class, id);
    }

    @Test
    void createThenReadThenDuplicateKeepsOneRow() throws Exception {
        String token = officer();

        String location = mvc.perform(post(CASES).header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"businessKey":"CASE-001","title":"Card blocked"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("New"))
                .andReturn().getResponse().getHeader("Location");

        mvc.perform(get(location).header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.businessKey").value("CASE-001"))
                .andExpect(jsonPath("$.title").value("Card blocked"));

        mvc.perform(post(CASES).header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"businessKey":"CASE-001","title":"Card blocked again"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE"));

        assertEquals(1, cases.count(new CaseNumber("CASE-001")));
    }

    @Test
    void anonymousCreateIs401AndNothingIsStored() throws Exception {
        mvc.perform(post(CASES)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"businessKey":"CASE-002","title":"Card blocked"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.message").value("valid token required"));

        assertEquals(0, cases.count(new CaseNumber("CASE-002")));
    }

    @Test
    void badUsernameAndBadPasswordShareOneMessage() throws Exception {
        for (String body : new String[]{
                "{\"username\":\"nobody\",\"password\":\"" + OFFICER_PASSWORD + "\"}",
                "{\"username\":\"nargiz\",\"password\":\"wrong\"}"}) {
            mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                    .andExpect(jsonPath("$.message").value("bad username or password"))
                    .andExpect(jsonPath("$.accessToken").doesNotExist());
        }
    }

    @Test
    void blankLoginFieldIs400() throws Exception {
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"\",\"password\":\"" + OFFICER_PASSWORD + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION"))
                .andExpect(jsonPath("$.message").value("username must not be blank"));
    }

    @Test
    void forgedTokenIs401() throws Exception {
        mvc.perform(get(CASES + "/00000000-0000-0000-0000-000000000099")
                        .header("Authorization", "Bearer hello"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void markerPathOfficerIs403SupervisorResolves() throws Exception {
        String officer = officer();
        String id = create(officer, "CASE-010");

        mvc.perform(post(CASES + "/" + id + "/take").header("Authorization", officer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("InProgress"));

        mvc.perform(post(CASES + "/" + id + "/resolve").header("Authorization", officer))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        assertEquals("InProgress", statusInTable(id));

        mvc.perform(post(CASES + "/" + id + "/resolve").header("Authorization", supervisor()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("Resolved"));
        assertEquals("Resolved", statusInTable(id));
    }

    @Test
    void supervisorCannotSkipTheStatusTable() throws Exception {
        String supervisor = supervisor();
        String id = create(supervisor, "CASE-011");

        mvc.perform(post(CASES + "/" + id + "/resolve").header("Authorization", supervisor))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TRANSITION_NOT_ALLOWED"));
        assertEquals("New", statusInTable(id));
    }

    @Test
    void listShowsNewAndResolvedCasesFromTheTable() throws Exception {
        String officer = officer();
        String waiting = create(officer, "CASE-020");
        String done = create(officer, "CASE-021");
        mvc.perform(post(CASES + "/" + done + "/take").header("Authorization", officer))
                .andExpect(status().isOk());
        mvc.perform(post(CASES + "/" + done + "/resolve").header("Authorization", supervisor()))
                .andExpect(status().isOk());

        mvc.perform(get(CASES).header("Authorization", officer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[?(@.id == '" + waiting + "')].status").value("New"))
                .andExpect(jsonPath("$[?(@.id == '" + done + "')].status").value("Resolved"))
                .andExpect(jsonPath("$[?(@.id == '" + done + "')].title").value("Card blocked"));
    }

    @Test
    void meShowsTheUserAndRole() throws Exception {
        mvc.perform(get("/api/me").header("Authorization", supervisor()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("asiya"))
                .andExpect(jsonPath("$.authorities[0]").value("ROLE_SUPERVISOR"));
    }

    @Test
    void unknownUuidIs404() throws Exception {
        mvc.perform(get(CASES + "/00000000-0000-0000-0000-000000000099").header("Authorization", officer()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void healthAndInfoAreOpenWithoutToken() throws Exception {
        mvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components").doesNotExist());

        mvc.perform(get("/actuator/info"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.app.name").value("bank-case-management"));
    }

    @Test
    void dangerousActuatorEndpointsAre404() throws Exception {
        String supervisor = supervisor();
        for (String path : new String[]{"/actuator/env", "/actuator/metrics", "/actuator/beans", "/actuator/heapdump"}) {
            mvc.perform(get(path)).andExpect(status().isNotFound());
            mvc.perform(get(path).header("Authorization", supervisor)).andExpect(status().isNotFound());
        }
    }

    @Test
    void authPageIsServedWithoutToken() throws Exception {
        mvc.perform(get("/index.html"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Bank Case Management")))
                .andExpect(content().string(not(containsString("Please sign in"))));
    }

    @Test
    void openApiListsTheContract() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/bank-cases'].post.responses['201']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/bank-cases'].post.responses['400']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/bank-cases'].post.responses['409']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/bank-cases/{id}'].get.responses['200']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/bank-cases/{id}'].get.responses['404']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/auth/login'].post.responses['200']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/auth/login'].post.responses['400']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/auth/login'].post.responses['401']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/bank-cases/{id}/resolve'].post.responses['200']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/bank-cases/{id}/resolve'].post.responses['401']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/bank-cases/{id}/resolve'].post.responses['403']").exists())
                .andExpect(jsonPath("$.paths['/api/me'].get.responses['200']").exists())
                .andExpect(jsonPath("$.paths['/api/me'].get.responses['401']").exists())
                .andExpect(jsonPath("$.components.schemas.CreateCase.required").value(
                        containsInAnyOrder("businessKey", "title")))
                .andExpect(content().string(not(containsString("CaseEntity"))));
    }
}

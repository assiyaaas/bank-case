package com.example.bankcase.handler;

import com.example.bankcase.config.BankCaseManagementApplication;
import com.example.bankcase.config.CaseService;
import com.example.bankcase.config.SecurityConfig;
import com.example.bankcase.domain.CaseId;
import com.example.bankcase.domain.CaseNumber;
import com.example.bankcase.domain.CaseView;
import com.example.bankcase.domain.DuplicateCase;
import com.example.bankcase.domain.MissingCase;
import com.example.bankcase.domain.TransitionNotAllowed;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import com.jayway.jsonpath.JsonPath;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.emptyOrNullString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {CaseController.class, MeController.class})
@ContextConfiguration(classes = BankCaseManagementApplication.class)
@Import({SecurityConfig.class, SecurityErrors.class, CorrelationFilter.class})
class CaseControllerWebTest {

    private static final String CASES = "/api/v1/bank-cases";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private CaseService service;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    private static RequestPostProcessor officer() {
        return jwt().jwt(t -> t.subject("nargiz")).authorities(new SimpleGrantedAuthority("ROLE_OFFICER"));
    }

    private static RequestPostProcessor supervisor() {
        return jwt().jwt(t -> t.subject("asiya")).authorities(new SimpleGrantedAuthority("ROLE_SUPERVISOR"));
    }

    @Test
    void noTokenIs401AndServiceNeverRuns() throws Exception {
        mvc.perform(get(CASES + "/" + UUID.randomUUID()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.message").value("valid token required"))
                .andExpect(jsonPath("$.correlationId", not(emptyOrNullString())));

        verifyNoInteractions(service);
    }

    @Test
    void anonymousCreateIs401() throws Exception {
        mvc.perform(post(CASES)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"businessKey":"CASE-001","title":"Card blocked"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

        verifyNoInteractions(service);
    }

    @Test
    void officerCannotResolve() throws Exception {
        mvc.perform(post(CASES + "/" + UUID.randomUUID() + "/resolve").with(officer())
                        .header("X-Correlation-Id", "sec-403"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"))
                .andExpect(jsonPath("$.message").value("not allowed for your role"))
                .andExpect(jsonPath("$.correlationId").value("sec-403"));

        verifyNoInteractions(service);
    }

    @Test
    void supervisorResolvesWithTheNameFromTheToken() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.resolve(new CaseId(id), "asiya"))
                .thenReturn(new CaseView(new CaseId(id), new CaseNumber("CASE-001"), "Resolved", "Card blocked"));

        mvc.perform(post(CASES + "/" + id + "/resolve").with(supervisor())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"actor":"somebody-else","role":"SUPERVISOR"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("Resolved"));

        verify(service).resolve(new CaseId(id), "asiya");
    }

    @Test
    void listShowsEveryCaseWithNumberTitleAndStatus() throws Exception {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        when(service.list()).thenReturn(List.of(
                new CaseView(new CaseId(first), new CaseNumber("BC-1004"), "New", "Unknown card payment abroad"),
                new CaseView(new CaseId(second), new CaseNumber("BC-1001"), "Resolved", "Card blocked")));

        mvc.perform(get(CASES).with(officer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].businessKey").value("BC-1004"))
                .andExpect(jsonPath("$[0].title").value("Unknown card payment abroad"))
                .andExpect(jsonPath("$[0].status").value("New"))
                .andExpect(jsonPath("$[1].status").value("Resolved"));
    }

    @Test
    void anonymousListIs401() throws Exception {
        mvc.perform(get(CASES))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

        verifyNoInteractions(service);
    }

    @Test
    void officerTakesACaseIntoWork() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.take(new CaseId(id), "nargiz"))
                .thenReturn(new CaseView(new CaseId(id), new CaseNumber("CASE-001"), "InProgress", "Card blocked"));

        mvc.perform(post(CASES + "/" + id + "/take").with(officer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("InProgress"));
    }

    @Test
    void forbiddenMoveIs409() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.resolve(any(CaseId.class), anyString()))
                .thenThrow(new TransitionNotAllowed("Transition from New to Resolved is not allowed."));

        mvc.perform(post(CASES + "/" + id + "/resolve").with(supervisor()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TRANSITION_NOT_ALLOWED"));
    }

    @Test
    void meReturnsTheUserFromTheToken() throws Exception {
        mvc.perform(get("/api/me").with(officer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("nargiz"))
                .andExpect(jsonPath("$.authorities[0]").value("ROLE_OFFICER"));
    }

    @Test
    void meWithoutTokenIs401() throws Exception {
        mvc.perform(get("/api/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void unlistedPathWithTokenIs403() throws Exception {
        mvc.perform(get("/internal/admin").with(supervisor()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void validBodyIsCreatedWithLocation() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.register(any(CaseId.class), eq(new CaseNumber("CASE-001")), eq("Card blocked")))
                .thenReturn(new CaseView(new CaseId(id), new CaseNumber("CASE-001"), "New", "Card blocked"));

        mvc.perform(post(CASES).with(officer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"businessKey":"CASE-001","title":"Card blocked"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", endsWith("/api/v1/bank-cases/" + id)))
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.businessKey").value("CASE-001"))
                .andExpect(jsonPath("$.status").value("New"))
                .andExpect(jsonPath("$.title").value("Card blocked"));
    }

    @Test
    void blankTitleIs400AndServiceNeverRuns() throws Exception {
        mvc.perform(post(CASES).with(officer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"businessKey":"CASE-001","title":"   "}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION"))
                .andExpect(jsonPath("$.message").value("title must not be blank"))
                .andExpect(jsonPath("$.correlationId", not(emptyOrNullString())));

        verifyNoInteractions(service);
    }

    @Test
    void blankBusinessKeyIs400() throws Exception {
        mvc.perform(post(CASES).with(officer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"businessKey":"","title":"Card blocked"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION"))
                .andExpect(jsonPath("$.message").value("businessKey must not be blank"));

        verifyNoInteractions(service);
    }

    @Test
    void titleOf121CharactersIs400() throws Exception {
        String title = "x".repeat(121);

        mvc.perform(post(CASES).with(officer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"businessKey\":\"CASE-001\",\"title\":\"" + title + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION"))
                .andExpect(jsonPath("$.message").value(containsString("size must be between 0 and 120")));
    }

    @Test
    void titleOf120CharactersIsCreated() throws Exception {
        String title = "x".repeat(120);
        UUID id = UUID.randomUUID();
        when(service.register(any(CaseId.class), eq(new CaseNumber("CASE-001")), eq(title)))
                .thenReturn(new CaseView(new CaseId(id), new CaseNumber("CASE-001"), "New", title));

        mvc.perform(post(CASES).with(officer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"businessKey\":\"CASE-001\",\"title\":\"" + title + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", endsWith("/api/v1/bank-cases/" + id)))
                .andExpect(jsonPath("$.status").value("New"))
                .andExpect(jsonPath("$.title").value(title));
    }

    @Test
    void bodyThatIsNotJsonIs400() throws Exception {
        mvc.perform(post(CASES).with(officer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION"))
                .andExpect(jsonPath("$.message").value("body must be JSON"));
    }

    @Test
    void wrongContentTypeIs415() throws Exception {
        mvc.perform(post(CASES).with(officer())
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("CASE-001"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED"));
    }

    @Test
    void missingCaseIs404() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.require(new CaseId(id))).thenThrow(new MissingCase(new CaseId(id)));

        mvc.perform(get(CASES + "/" + id).with(officer()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void duplicateBusinessKeyIs409() throws Exception {
        when(service.register(any(CaseId.class), eq(new CaseNumber("CASE-001")), eq("Card blocked again")))
                .thenThrow(new DuplicateCase(new CaseNumber("CASE-001")));

        mvc.perform(post(CASES).with(officer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"businessKey":"CASE-001","title":"Card blocked again"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE"))
                .andExpect(jsonPath("$.message").value(containsString("CASE-001")));
    }

    @Test
    void businessKeyInThePathIs400NotFound() throws Exception {
        mvc.perform(get(CASES + "/CASE-001").with(officer()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION"))
                .andExpect(jsonPath("$.message").value("id must be a UUID"));

        verifyNoInteractions(service);
    }

    @Test
    void correlationHeaderComesBackInTheErrorBody() throws Exception {
        mvc.perform(post(CASES).with(officer())
                        .header("X-Correlation-Id", "req-42")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"businessKey":"CASE-001","title":""}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.correlationId").value("req-42"));
    }

    @Test
    void unexpectedErrorIs500WithoutInternals() throws Exception {
        UUID id = UUID.randomUUID();
        when(service.require(new CaseId(id))).thenThrow(new IllegalStateException("Unknown status in database: X"));

        mvc.perform(get(CASES + "/" + id).with(officer()))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL"))
                .andExpect(jsonPath("$.message").value("unexpected error"))
                .andExpect(jsonPath("$.trace").doesNotExist())
                .andExpect(jsonPath("$.exception").doesNotExist());
    }

    @Test
    void ownCorrelationIdComesBackInHeaderAndBody() throws Exception {
        mvc.perform(get(CASES + "/" + UUID.randomUUID()).header("X-Correlation-Id", "bank-4421"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("X-Correlation-Id", "bank-4421"))
                .andExpect(jsonPath("$.correlationId").value("bank-4421"));
    }

    @Test
    void missingHeaderGetsOneUuidInHeaderAndBody() throws Exception {
        MvcResult r = mvc.perform(get(CASES + "/" + UUID.randomUUID()))
                .andExpect(status().isUnauthorized())
                .andReturn();
        String id = r.getResponse().getHeader("X-Correlation-Id");
        assertEquals(id, UUID.fromString(id).toString());
        assertEquals(id, JsonPath.read(r.getResponse().getContentAsString(), "$.correlationId"));
    }

    @Test
    void tooLongHeaderIsReplacedOnce() throws Exception {
        String longId = "a".repeat(65);
        MvcResult r = mvc.perform(get(CASES + "/" + UUID.randomUUID()).header("X-Correlation-Id", longId))
                .andExpect(status().isUnauthorized())
                .andReturn();
        String id = r.getResponse().getHeader("X-Correlation-Id");
        assertNotEquals(longId, id);
        assertEquals(id, JsonPath.read(r.getResponse().getContentAsString(), "$.correlationId"));
    }

    @Test
    void forbiddenUsesTheFilterId() throws Exception {
        mvc.perform(post(CASES + "/" + UUID.randomUUID() + "/resolve").with(officer())
                        .header("X-Correlation-Id", "bank-403"))
                .andExpect(status().isForbidden())
                .andExpect(header().string("X-Correlation-Id", "bank-403"))
                .andExpect(jsonPath("$.correlationId").value("bank-403"));
    }
}

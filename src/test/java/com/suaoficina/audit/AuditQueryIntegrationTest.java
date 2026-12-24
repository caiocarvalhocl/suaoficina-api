package com.suaoficina.audit;

import com.suaoficina.IntegrationTest;
import com.suaoficina.user.Role;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import java.time.Clock;
import java.time.LocalDateTime;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AuditQueryIntegrationTest extends IntegrationTest {
    @Autowired
    private AuditLogger audit;

    @Autowired
    private AuditCleanup cleanup;

    @Autowired
    private Clock clock;

    @MockitoSpyBean
    private AuditEventWriter writer;

    @Test
    void persistsSanitizedEventsAndFiltersPages() throws Exception {
        audit.event("TEST_EVENT", admin.getId(), "userId", admin.getId(), "private", "secret");
        audit.loginIp("LOGIN_FAILURE", "192.0.2.66");
        var date = LocalDateTime.now(clock).toLocalDate().toString();
        mockMvc.perform(authorized(get("/audit-events")).param("event", "TEST_EVENT")
                .param("actorId", admin.getId().toString()).param("from", date).param("to", date).param("size", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].actorName").value(admin.getName()))
                .andExpect(jsonPath("$.content[0].details").value("userId=" + admin.getId()));
        mockMvc.perform(authorized(get("/audit-events")).param("event", "LOGIN_FAILURE"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content[0].ip").value("192.0.2.66"));
        mockMvc.perform(authorized(get("/audit-events")).param("size", "1").param("page", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content.length()").value(1));
        mockMvc.perform(authorized(get("/audit-events/types")))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0]").value("LOGIN_FAILURE"))
                .andExpect(jsonPath("$[1]").value("TEST_EVENT"));
    }

    @Test
    void retainsEventsAfterActorDeletionAndRestrictsAccess() throws Exception {
        var operator = createUser("audit-operator@test.com", Role.OPERADOR);
        audit.event("TEST_EVENT", operator.getId(), "userId", operator.getId());
        for (var user : java.util.List.of(operator, createUser("audit-mechanic@test.com", Role.MECANICO))) {
            mockMvc.perform(get("/audit-events").header("Authorization", bearer(user))).andExpect(status().isForbidden());
            mockMvc.perform(get("/audit-events/types").header("Authorization", bearer(user))).andExpect(status().isForbidden());
        }
        mockMvc.perform(authorized(delete("/users/{id}", operator.getId()))).andExpect(status().isNoContent());
        mockMvc.perform(authorized(get("/audit-events")).param("event", "TEST_EVENT"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content[0].actorId").value(operator.getId()))
                .andExpect(jsonPath("$.content[0].actorName").doesNotExist());
    }

    @Test
    void recordingFailureDoesNotBreakCommittedBusinessOperation() throws Exception {
        doThrow(new IllegalStateException("simulated failure")).when(writer).save(any());
        mockMvc.perform(authorized(post("/auth/2fa/setup"))).andExpect(status().isOk());
        assertThat(userRepository.findById(admin.getId()).orElseThrow().getTotpSecretEncrypted()).isNotBlank();
        assertThat(auditEvents.findTypes()).doesNotContain("TWO_FACTOR_SETUP_STARTED");
    }

    @Test
    void removesOnlyEventsOlderThanRetention() {
        var now = LocalDateTime.now(clock);
        auditEvents.save(AuditEvent.builder().event("OLD").occurredAt(now.minusDays(366)).details("").build());
        auditEvents.save(AuditEvent.builder().event("RECENT").occurredAt(now.minusDays(364)).details("").build());
        cleanup.cleanExpired();
        assertThat(auditEvents.findTypes()).containsExactly("RECENT");
    }
}

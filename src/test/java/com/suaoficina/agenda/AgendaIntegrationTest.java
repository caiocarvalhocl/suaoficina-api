package com.suaoficina.agenda;

import com.suaoficina.IntegrationTest;
import com.suaoficina.client.Client;
import com.suaoficina.serviceorder.ServiceOrder;
import com.suaoficina.serviceorder.ServiceOrderStatus;
import com.suaoficina.user.Role;
import com.suaoficina.user.User;
import com.suaoficina.vehicle.Vehicle;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AgendaIntegrationTest extends IntegrationTest {
    @TestConfiguration
    static class FixedClockConfig {
        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(Instant.parse("2026-03-11T02:30:00Z"), ZoneId.of("America/Sao_Paulo"));
        }
    }

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private Client client;
    private Vehicle vehicle;

    @BeforeEach
    void setUp() {
        client = clientRepository.save(Client.builder().name("Cliente").build());
        vehicle = vehicleRepository.save(Vehicle.builder().client(client).brand("Honda").model("CG")
                .licensePlate("ABC1234").build());
    }

    private ServiceOrder save(ServiceOrderStatus status, String delivery, User responsible) {
        return serviceOrderRepository.save(ServiceOrder.builder().client(client).vehicle(vehicle).user(admin)
                .responsible(responsible).status(status).totalAmount(BigDecimal.TEN)
                .reportedProblem("a".repeat(150))
                .expectedDeliveryAt(delivery == null ? null : LocalDateTime.parse(delivery)).build());
    }

    @Test
    @DisplayName("deve validar período obrigatório, datas invertidas e limite de 62 dias inclusivos")
    void validatesPeriod() throws Exception {
        mockMvc.perform(authorized(get("/agenda"))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("As datas inicial e final da agenda são obrigatórias"));
        mockMvc.perform(authorized(get("/agenda").param("from", "2026-03-11").param("to", "2026-03-10")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(authorized(get("/agenda").param("from", "2026-01-01").param("to", "2026-03-04")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(authorized(get("/agenda").param("from", "2026-01-01").param("to", "2026-03-03")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.days.length()").value(62));
        mockMvc.perform(authorized(get("/agenda").param("from", "2026-02-30").param("to", "2026-03-03")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/agenda")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("deve retornar 403 quando a troca de senha estiver pendente")
    void rejectsTemporaryPassword() throws Exception {
        var mechanic = createUser("temporary@test.com", Role.MECANICO);
        mechanic.setMustChangePassword(true);
        userRepository.save(mechanic);
        mockMvc.perform(get("/agenda").param("from", "2026-03-10").param("to", "2026-03-10")
                        .header("Authorization", bearer(mechanic)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PASSWORD_CHANGE_REQUIRED"));
    }

    @Test
    @DisplayName("deve agrupar entregas por dia local e contar atrasos e ordens sem previsão")
    void groupsAndCounts() throws Exception {
        var late = save(ServiceOrderStatus.QUOTE, "2026-03-09T23:30:00", null);
        var second = save(ServiceOrderStatus.OPEN, "2026-03-10T23:30:00", null);
        var first = save(ServiceOrderStatus.IN_PROGRESS, "2026-03-10T00:30:00", null);
        var tie = save(ServiceOrderStatus.WAITING_PARTS, "2026-03-10T23:30:00", null);
        save(ServiceOrderStatus.OPEN, "2026-03-11T00:30:00", null);
        save(ServiceOrderStatus.OPEN, null, null);
        save(ServiceOrderStatus.QUOTE, null, null);
        for (var closed : new ServiceOrderStatus[]{ServiceOrderStatus.COMPLETED, ServiceOrderStatus.CANCELLED,
                ServiceOrderStatus.REJECTED}) {
            save(closed, "2026-03-10T01:00:00", null);
            save(closed, "2026-03-09T01:00:00", null);
            save(closed, null, null);
        }
        long before = serviceOrderRepository.count();
        mockMvc.perform(authorized(get("/agenda").param("from", "2026-03-10").param("to", "2026-03-12")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.days.length()").value(3))
                .andExpect(jsonPath("$.days[0].orders.length()").value(3))
                .andExpect(jsonPath("$.days[0].orders[0].id").value(first.getId()))
                .andExpect(jsonPath("$.days[0].orders[1].id").value(second.getId()))
                .andExpect(jsonPath("$.days[0].orders[2].id").value(tie.getId()))
                .andExpect(jsonPath("$.days[0].orders[0].reportedProblem").value("a".repeat(120)))
                .andExpect(jsonPath("$.days[1].orders.length()").value(1))
                .andExpect(jsonPath("$.days[2].orders.length()").value(0))
                .andExpect(jsonPath("$.overdue[0].id").value(late.getId()))
                .andExpect(jsonPath("$.overdueTotal").value(1))
                .andExpect(jsonPath("$.unscheduledCount").value(1));
        mockMvc.perform(authorized(get("/dashboard/summary"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.agenda.deliveriesToday").value(3))
                .andExpect(jsonPath("$.agenda.overdueCount").value(1))
                .andExpect(jsonPath("$.agenda.unscheduledCount").value(1));
        assertThat(serviceOrderRepository.count()).isEqualTo(before);
    }

    @Test
    @DisplayName("deve restringir agenda e contagens ao mecânico responsável e ocultar valores")
    void scopesMechanic() throws Exception {
        var mechanic = createUser("mechanic@test.com", Role.MECANICO);
        var operator = createUser("operator@test.com", Role.OPERADOR);
        var own = save(ServiceOrderStatus.OPEN, "2026-03-10T23:30:00", mechanic);
        save(ServiceOrderStatus.OPEN, "2026-03-10T23:30:00", null);
        save(ServiceOrderStatus.OPEN, "2026-03-09T23:30:00", mechanic);
        save(ServiceOrderStatus.OPEN, "2026-03-09T23:30:00", null);
        save(ServiceOrderStatus.WAITING_PARTS, null, mechanic);
        save(ServiceOrderStatus.WAITING_PARTS, null, null);
        mockMvc.perform(get("/agenda").param("from", "2026-03-10").param("to", "2026-03-10")
                        .header("Authorization", bearer(mechanic)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.days[0].orders.length()").value(1))
                .andExpect(jsonPath("$.days[0].orders[0].id").value(own.getId()))
                .andExpect(jsonPath("$.days[0].orders[0].totalAmount").doesNotExist())
                .andExpect(jsonPath("$.overdue[0].totalAmount").doesNotExist())
                .andExpect(jsonPath("$.overdueTotal").value(1))
                .andExpect(jsonPath("$.unscheduledCount").value(1));
        mockMvc.perform(get("/agenda").param("from", "2026-03-10").param("to", "2026-03-10")
                        .header("Authorization", bearer(operator)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.days[0].orders[0].totalAmount").value(10));
        mockMvc.perform(get("/dashboard/summary").header("Authorization", bearer(mechanic)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.agenda.deliveriesToday").value(1))
                .andExpect(jsonPath("$.agenda.overdueCount").value(1))
                .andExpect(jsonPath("$.agenda.unscheduledCount").value(1));
    }

    @Test
    @DisplayName("deve limitar atrasadas a 50 e manter a quantidade de consultas constante")
    void limitsOverdueAndQueries() throws Exception {
        var oldest = save(ServiceOrderStatus.OPEN, "2026-03-01T01:00:00", null);
        var statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            var request = authorized(get("/agenda").param("from", "2026-03-01").param("to", "2026-03-10"));
            statistics.clear();
            mockMvc.perform(request).andExpect(status().isOk());
            long queries = statistics.getPrepareStatementCount();
            for (int i = 0; i < 51; i++) {
                save(ServiceOrderStatus.OPEN, "2026-03-02T01:00:00", null);
            }
            statistics.clear();
            mockMvc.perform(request).andExpect(status().isOk())
                    .andExpect(jsonPath("$.overdue.length()").value(50))
                    .andExpect(jsonPath("$.overdue[0].id").value(oldest.getId()))
                    .andExpect(jsonPath("$.overdueTotal").value(52));
            assertThat(statistics.getPrepareStatementCount()).isEqualTo(queries);
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    @Test
    @DisplayName("deve filtrar e ordenar a lista de OS pela entrega prevista")
    void filtersList() throws Exception {
        var end = save(ServiceOrderStatus.OPEN, "2026-03-10T23:30:00", null);
        var start = save(ServiceOrderStatus.OPEN, "2026-03-10T00:30:00", null);
        save(ServiceOrderStatus.OPEN, "2026-03-11T00:30:00", null);
        save(ServiceOrderStatus.OPEN, null, null);
        mockMvc.perform(authorized(get("/service-orders").param("expectedFrom", "2026-03-10")
                        .param("expectedTo", "2026-03-10").param("sort", "expectedDeliveryAt,asc")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].id").value(start.getId()))
                .andExpect(jsonPath("$.content[1].id").value(end.getId()));
        mockMvc.perform(authorized(get("/service-orders").param("expectedFrom", "2026-03-11")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));
        mockMvc.perform(authorized(get("/service-orders").param("expectedTo", "2026-03-10")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2));
        mockMvc.perform(authorized(get("/service-orders").param("expectedFrom", "2026-03-11")
                        .param("expectedTo", "2026-03-10")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("A data inicial de entrega prevista não pode ser posterior à data final"));
    }
}

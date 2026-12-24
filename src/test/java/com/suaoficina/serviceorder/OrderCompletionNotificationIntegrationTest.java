package com.suaoficina.serviceorder;

import com.suaoficina.IntegrationTest;
import com.suaoficina.client.Client;
import com.suaoficina.mail.EmailSender;
import com.suaoficina.vehicle.Vehicle;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.MediaType;
import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class OrderCompletionNotificationIntegrationTest extends IntegrationTest {
    @MockitoBean
    private EmailSender emailSender;

    @org.springframework.beans.factory.annotation.Autowired
    private OrderNotificationService notificationService;

    @org.springframework.beans.factory.annotation.Autowired
    private java.time.Clock clock;

    @Test
    void sendsNotificationAfterCompletion() throws Exception {
        long id = complete("cliente@example.com", true);
        awaitStatus(ServiceOrderNotification.Status.SENT);
        verify(emailSender).send(eq("cliente@example.com"), contains("está pronto"),
                argThat(body -> body.contains("OS #" + id) && body.contains("CG 160")
                        && body.contains("ABC1234") && body.contains("50.00")
                        && !body.contains("Telefone privado") && !body.contains("Nota interna")
                        && !body.contains("Endereço privado")), anyString());
        mockMvc.perform(authorized(get("/service-orders/{id}", id)))
                .andExpect(jsonPath("$.completionNotifiedAt").isNotEmpty());
        mockMvc.perform(authorized(patch("/service-orders/{id}/status", id)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"COMPLETED\"}"))
                .andExpect(status().isBadRequest());
        assertThat(notifications.count()).isEqualTo(1);
    }

    @Test
    void schedulesAnotherNotificationForAnotherCompletion() throws Exception {
        long id = complete("cliente@example.com", true);
        awaitStatus(ServiceOrderNotification.Status.SENT);
        var order = serviceOrderRepository.findById(id).orElseThrow();
        order.setStatus(ServiceOrderStatus.IN_PROGRESS);
        order.setCompletedAt(null);
        serviceOrderRepository.save(order);
        mockMvc.perform(authorized(patch("/service-orders/{id}/status", id)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"COMPLETED\"}"))
                .andExpect(status().isOk());
        Instant deadline = Instant.now().plus(Duration.ofSeconds(5));
        while (notifications.count() < 2 && Instant.now().isBefore(deadline)) {
            Thread.sleep(20);
        }
        assertThat(notifications.findAll()).hasSize(2).allSatisfy(notification ->
                assertThat(notification.getStatus()).isEqualTo(ServiceOrderNotification.Status.SENT));
        verify(emailSender, times(2)).send(anyString(), anyString(), anyString(), anyString());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void skipsWhenNoAddressOrOptedOut(boolean optIn) throws Exception {
        complete(optIn ? null : "cliente@example.com", optIn);
        awaitStatus(ServiceOrderNotification.Status.SKIPPED);
        verifyNoInteractions(emailSender);
    }

    @Test
    void deliveryFailureDoesNotUndoCompletion() throws Exception {
        doThrow(new IllegalStateException("SMTP indisponível")).when(emailSender)
                .send(anyString(), anyString(), anyString(), anyString());
        long id = complete("cliente@example.com", true);
        awaitStatus(ServiceOrderNotification.Status.FAILED);
        assertThat(serviceOrderRepository.findById(id).orElseThrow().getStatus()).isEqualTo(ServiceOrderStatus.COMPLETED);
        mockMvc.perform(authorized(get("/service-orders/{id}", id)))
                .andExpect(jsonPath("$.completionNotifiedAt").isEmpty());
    }

    @Test
    void retriesWithBackoffAndStopsAfterThreeAdditionalFailures() throws Exception {
        doThrow(new IllegalStateException("SMTP unavailable")).when(emailSender)
                .send(anyString(), anyString(), anyString(), anyString());
        long id = complete("cliente@example.com", true);
        awaitStatus(ServiceOrderNotification.Status.FAILED);
        var first = notifications.findAll().getFirst();
        assertThat(first.getAttempts()).isEqualTo(1);
        assertThat(first.getNextAttemptAt()).isBetween(first.getCreatedAt().plusMinutes(5).minusSeconds(1),
                first.getCreatedAt().plusMinutes(5).plusSeconds(1));
        mockMvc.perform(authorized(post("/service-orders/{id}/notifications/resend", id)))
                .andExpect(status().isBadRequest());
        for (int attempt = 2; attempt <= 4; attempt++) {
            var result = forceRetry(first.getId(), attempt);
            assertThat(result.getStatus()).isEqualTo(ServiceOrderNotification.Status.FAILED);
            if (attempt < 4) {
                long delay = attempt == 2 ? 30 : 120;
                assertThat(result.getNextAttemptAt()).isBetween(
                        java.time.LocalDateTime.now(clock).plusMinutes(delay).minusSeconds(5),
                        java.time.LocalDateTime.now(clock).plusMinutes(delay).plusSeconds(5));
            } else {
                assertThat(result.getNextAttemptAt()).isNull();
            }
        }
        verify(emailSender, times(4)).send(anyString(), anyString(), anyString(), anyString());
        reset(emailSender);
        var mechanic = createUser("mechanic@example.com", com.suaoficina.user.Role.MECANICO);
        mockMvc.perform(post("/service-orders/{id}/notifications/resend", id)
                        .header("Authorization", bearer(mechanic)))
                .andExpect(status().isForbidden());
        var operator = createUser("operator@example.com", com.suaoficina.user.Role.OPERADOR);
        mockMvc.perform(post("/service-orders/{id}/notifications/resend", id)
                        .header("Authorization", bearer(operator)))
                .andExpect(status().isAccepted());
        Instant deadline = Instant.now().plusSeconds(5);
        while (notifications.findAll().stream().noneMatch(n -> n.getStatus() == ServiceOrderNotification.Status.SENT)
                && Instant.now().isBefore(deadline)) {
            Thread.sleep(20);
        }
        assertThat(notifications.findAll()).hasSize(2).anySatisfy(n -> {
            assertThat(n.getStatus()).isEqualTo(ServiceOrderNotification.Status.SENT);
            assertThat(n.getAttempts()).isEqualTo(1);
            assertThat(n.getSentAt()).isNotNull();
        });
    }

    @Test
    void permanentDeliveryFailureDoesNotScheduleRetry() throws Exception {
        doThrow(new org.springframework.mail.MailPreparationException("invalid address"))
                .when(emailSender).send(anyString(), anyString(), anyString(), anyString());
        complete("cliente@example.com", true);
        awaitStatus(ServiceOrderNotification.Status.FAILED);
        var notification = notifications.findAll().getFirst();
        assertThat(notification.getAttempts()).isEqualTo(1);
        assertThat(notification.getNextAttemptAt()).isNull();
        assertThat(notification.getLastError()).isEqualTo("DELIVERY_FAILED");
    }

    @Test
    void retriesUsingCurrentEmail() throws Exception {
        doThrow(new IllegalStateException("SMTP unavailable")).when(emailSender)
                .send(anyString(), anyString(), anyString(), anyString());
        complete("cliente@example.com", true);
        awaitStatus(ServiceOrderNotification.Status.FAILED);
        var client = clientRepository.findAll().getFirst();
        client.setEmail("updated@example.com");
        clientRepository.save(client);
        reset(emailSender);
        var result = forceRetry(notifications.findAll().getFirst().getId(), 2);
        assertThat(result.getStatus()).isEqualTo(ServiceOrderNotification.Status.SENT);
        assertThat(result.getNextAttemptAt()).isNull();
        verify(emailSender).send(eq("updated@example.com"), anyString(), anyString(), anyString());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void skipsRetryWhenCustomerNoLongerAllowsDelivery(boolean optOut) throws Exception {
        doThrow(new IllegalStateException("SMTP unavailable")).when(emailSender)
                .send(anyString(), anyString(), anyString(), anyString());
        complete("cliente@example.com", true);
        awaitStatus(ServiceOrderNotification.Status.FAILED);
        var client = clientRepository.findAll().getFirst();
        if (optOut) {
            client.setEmailNotifications(false);
        } else {
            client.setEmail(null);
        }
        clientRepository.save(client);
        reset(emailSender);
        var notification = notifications.findAll().getFirst();
        notification.setNextAttemptAt(java.time.LocalDateTime.now(clock).minusSeconds(1));
        notifications.save(notification);
        notificationService.retry(notification.getId());
        Instant deadline = Instant.now().plusSeconds(5);
        while (notifications.findById(notification.getId()).orElseThrow().getStatus()
                != ServiceOrderNotification.Status.SKIPPED && Instant.now().isBefore(deadline)) {
            Thread.sleep(20);
        }
        assertThat(notifications.findById(notification.getId()).orElseThrow().getStatus())
                .isEqualTo(ServiceOrderNotification.Status.SKIPPED);
        verifyNoInteractions(emailSender);
    }

    private ServiceOrderNotification forceRetry(Long id, int attempts) throws InterruptedException {
        var notification = notifications.findById(id).orElseThrow();
        notification.setNextAttemptAt(java.time.LocalDateTime.now(clock).minusSeconds(1));
        notifications.save(notification);
        notificationService.retry(id);
        Instant deadline = Instant.now().plusSeconds(5);
        while (notifications.findById(id).orElseThrow().getAttempts() < attempts
                && Instant.now().isBefore(deadline)) {
            Thread.sleep(20);
        }
        var result = notifications.findById(id).orElseThrow();
        assertThat(result.getAttempts()).isEqualTo(attempts);
        return result;
    }

    private long complete(String email, boolean optIn) throws Exception {
        Client client = clientRepository.save(Client.builder().name("Cliente")
                .email(email).emailNotifications(optIn).phone("Telefone privado")
                .address("Endereço privado").notes("Nota interna").build());
        Vehicle vehicle = vehicleRepository.save(Vehicle.builder().client(client).brand("Honda").model("CG 160")
                .licensePlate("ABC1234").build());
        String response = mockMvc.perform(authorized(post("/service-orders"))
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"clientId":%d,"vehicleId":%d,"notes":"Nota interna",
                                  "items":[{"type":"SERVICE","description":"Serviço","quantity":1,"unitPrice":50}]}
                                """.formatted(client.getId(), vehicle.getId())))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long id = objectMapper.readTree(response).get("id").asLong();
        mockMvc.perform(authorized(post("/service-orders/{id}/approval", id))).andExpect(status().isOk());
        mockMvc.perform(authorized(patch("/service-orders/{id}/status", id)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"IN_PROGRESS\"}")).andExpect(status().isOk());
        mockMvc.perform(authorized(patch("/service-orders/{id}/status", id)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"COMPLETED\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("COMPLETED"));
        return id;
    }

    private void awaitStatus(ServiceOrderNotification.Status status) throws InterruptedException {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(5));
        while (notifications.count() == 0 && Instant.now().isBefore(deadline)) {
            Thread.sleep(20);
        }
        assertThat(notifications.findAll()).singleElement().satisfies(notification -> {
            assertThat(notification.getType()).isEqualTo(ServiceOrderNotification.Type.ORDER_COMPLETED);
            assertThat(notification.getStatus()).isEqualTo(status);
        });
    }
}

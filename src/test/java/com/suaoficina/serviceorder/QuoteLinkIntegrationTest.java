package com.suaoficina.serviceorder;

import com.suaoficina.IntegrationTest;
import com.suaoficina.client.Client;
import com.suaoficina.mail.EmailSender;
import com.suaoficina.product.Product;
import com.suaoficina.user.Role;
import com.suaoficina.vehicle.Vehicle;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.MediaType;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class QuoteLinkIntegrationTest extends IntegrationTest {
    @MockitoBean
    private EmailSender emailSender;

    @org.springframework.beans.factory.annotation.Autowired
    private QuoteLinkCleanup cleanup;

    @org.springframework.beans.factory.annotation.Autowired
    private OrderNotificationService notificationService;

    @org.springframework.beans.factory.annotation.Autowired
    private java.time.Clock clock;

    private Client client;
    private Vehicle vehicle;
    private Product product;

    @BeforeEach
    void setUp() {
        client = clientRepository.save(Client.builder().name("Maria Silva").email("maria@example.com")
                .phone("999999999").address("Rua privada").notes("Nota privada").build());
        vehicle = vehicleRepository.save(Vehicle.builder().client(client).licensePlate("ABC1234")
                .brand("Honda").model("CG 160").build());
        product = productRepository.save(Product.builder().name("Óleo").salePrice(new BigDecimal("25.00"))
                .costPrice(new BigDecimal("12.00")).stockQuantity(10).build());
    }

    @Test
    void createsOnlyForEligibleOrdersAndAuthorizedStaff() throws Exception {
        long id = quote();
        long emptyId = serviceOrderRepository.save(ServiceOrder.builder().client(client).vehicle(vehicle)
                .user(admin).build()).getId();
        performAsync(authorized(post("/service-orders/{id}/quote-link", emptyId)))
                .andExpect(status().isBadRequest());
        var mechanic = createUser("mechanic@example.com", Role.MECANICO);
        performAsync(post("/service-orders/{id}/quote-link", id).header("Authorization", bearer(mechanic)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/service-orders/{id}/quote-link", id).header("Authorization", bearer(mechanic)))
                .andExpect(status().isForbidden());
        mockMvc.perform(authorized(get("/service-orders/{id}/quote-link", id))).andExpect(status().isNotFound());
        var operator = createUser("operator@example.com", Role.OPERADOR);
        performAsync(post("/service-orders/{id}/quote-link", id).header("Authorization", bearer(operator)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.emailSent").value(true));
        mockMvc.perform(authorized(post("/service-orders/{id}/approval", id))).andExpect(status().isOk());
        performAsync(authorized(post("/service-orders/{id}/quote-link", id))).andExpect(status().isBadRequest());
        mockMvc.perform(authorized(get("/service-orders/{id}/quote-link", id)))
                .andExpect(jsonPath("$.status").value("REVOKED"));
    }

    @Test
    void failedQuoteDeliveryRetriesTheSameLink() throws Exception {
        doThrow(new IllegalStateException("SMTP unavailable")).when(emailSender)
                .send(anyString(), anyString(), anyString(), anyString());
        long id = quote();
        String response = performAsync(authorized(post("/service-orders/{id}/quote-link", id)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.emailSent").value(false))
                .andReturn().getResponse().getContentAsString();
        String link = objectMapper.readTree(response).get("link").asText();
        var notification = notifications.findAll().getFirst();
        assertThat(notification.getStatus()).isEqualTo(ServiceOrderNotification.Status.FAILED);
        assertThat(notification.getRetryBody()).isNotBlank().doesNotContain(link);
        notification.setNextAttemptAt(LocalDateTime.now(clock).minusSeconds(1));
        notifications.save(notification);
        reset(emailSender);
        notificationService.retry(notification.getId());
        var deadline = java.time.Instant.now().plusSeconds(5);
        while (notifications.findById(notification.getId()).orElseThrow().getStatus()
                != ServiceOrderNotification.Status.SENT && java.time.Instant.now().isBefore(deadline)) {
            Thread.sleep(20);
        }
        var result = notifications.findById(notification.getId()).orElseThrow();
        assertThat(result.getStatus()).isEqualTo(ServiceOrderNotification.Status.SENT);
        assertThat(result.getRetryBody()).isNull();
        verify(emailSender).send(eq("maria@example.com"), anyString(), contains(link), anyString());
        assertThat(quoteLinks.count()).isEqualTo(1);
    }

    @Test
    void exposesOnlyPublicSnapshotAndApprovesIdempotently() throws Exception {
        long id = quote();
        String token = link(id);
        var saved = quoteLinks.findAll().getFirst();
        assertThat(saved.getTokenHash()).isEqualTo(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(token.getBytes(StandardCharsets.UTF_8))));
        assertThat(saved.getSnapshot()).doesNotContain(token, "Maria Silva", "Rua privada", "Nota privada", "unitCost");
        verify(emailSender).send(eq("maria@example.com"), eq("Orçamento da OS #" + id), contains(token), anyString());

        mockMvc.perform(get("/public/quotes/{token}", token))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().string("Referrer-Policy", "no-referrer"))
                .andExpect(jsonPath("$.clientFirstName").value("Maria"))
                .andExpect(jsonPath("$.vehicle.plate").value("ABC1234"))
                .andExpect(jsonPath("$.items[0].unitCost").doesNotExist())
                .andExpect(jsonPath("$.notes").doesNotExist())
                .andExpect(jsonPath("$.clientName").doesNotExist())
                .andExpect(jsonPath("$.decision").isEmpty());
        mockMvc.perform(get("/public/quotes/{token}/private", token)).andExpect(status().isUnauthorized());
        mockMvc.perform(authorized(get("/public/quotes/{token}/private", token))).andExpect(status().isNotFound());
        mockMvc.perform(authorized(get("/public/quotes/{token}", token)))
                .andExpect(jsonPath("$.items[0].unitCost").doesNotExist());
        for (int attempt = 0; attempt < 2; attempt++) {
            mockMvc.perform(post("/public/quotes/{token}/approve", token))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.decision").value("APPROVED"));
        }
        assertThat(productRepository.findById(product.getId()).orElseThrow().getStockQuantity()).isEqualTo(8);
        assertThat(serviceOrderRepository.findById(id).orElseThrow().getStatus()).isEqualTo(ServiceOrderStatus.OPEN);
        mockMvc.perform(authorized(get("/service-orders/{id}/decisions", id)))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].channel").value("LINK"))
                .andExpect(jsonPath("$[0].decidedByUserId").isEmpty());
        mockMvc.perform(post("/public/quotes/{token}/reject", token))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.message").value("Orçamento já decidido"));
        mockMvc.perform(authorized(get("/service-orders/{id}/quote-link", id)))
                .andExpect(jsonPath("$.status").value("APPROVED"));
    }

    @Test
    void insufficientStockDoesNotExposeAvailableQuantity() throws Exception {
        long id = quote();
        String token = link(id);
        product.setStockQuantity(1);
        productRepository.save(product);
        mockMvc.perform(post("/public/quotes/{token}/approve", token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Algum item do orçamento está indisponível no momento. Entre em contato com a oficina."));
        assertThat(serviceOrderRepository.findById(id).orElseThrow().getStatus()).isEqualTo(ServiceOrderStatus.QUOTE);
        assertThat(stockMovementRepository.count()).isZero();
        assertThat(quoteLinks.findAll().getFirst().getDecision()).isNull();
    }

    @Test
    void rejectsWithoutStockMovement() throws Exception {
        long id = quote();
        String token = link(id);
        mockMvc.perform(post("/public/quotes/{token}/reject", token).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Muito caro\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.decision").value("REJECTED"));
        mockMvc.perform(post("/public/quotes/{token}/reject", token))
                .andExpect(status().isOk());
        assertThat(stockMovementRepository.count()).isZero();
        assertThat(serviceOrderRepository.findById(id).orElseThrow().getStatus()).isEqualTo(ServiceOrderStatus.REJECTED);
        mockMvc.perform(authorized(get("/service-orders/{id}/decisions", id)))
                .andExpect(jsonPath("$[0].reason").value("Muito caro"));
    }

    @Test
    void invalidatesOldLinksAndEditedQuotes() throws Exception {
        long id = quote();
        String oldToken = link(id);
        String token = link(id);
        assertInvalid(oldToken);
        mockMvc.perform(authorized(post("/service-orders/{id}/items", id)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"SERVICE\",\"description\":\"Serviço\",\"quantity\":1,\"unitPrice\":15}"))
                .andExpect(status().isCreated());
        assertInvalid(token);
        String expiredToken = link(id);
        var latest = quoteLinks.findFirstByServiceOrderIdOrderByIdDesc(id).orElseThrow();
        latest.setExpiresAt(LocalDateTime.now().minusDays(1));
        quoteLinks.save(latest);
        assertInvalid(expiredToken);
        assertInvalid("a".repeat(43));
    }

    @Test
    void limitsFailuresAndRequestsByIp() throws Exception {
        for (int attempt = 0; attempt < 10; attempt++) {
            mockMvc.perform(get("/public/quotes/{token}", "a".repeat(43))
                            .with(request -> { request.setRemoteAddr("192.0.2.10"); return request; }))
                    .andExpect(status().isNotFound());
        }
        mockMvc.perform(get("/public/quotes/{token}", "a".repeat(43))
                        .with(request -> { request.setRemoteAddr("192.0.2.10"); return request; }))
                .andExpect(status().isTooManyRequests()).andExpect(header().exists("Retry-After"));
        String token = link(quote());
        for (int attempt = 0; attempt < 60; attempt++) {
            mockMvc.perform(get("/public/quotes/{token}", token)
                            .with(request -> { request.setRemoteAddr("192.0.2.11"); return request; }))
                    .andExpect(status().isOk());
        }
        mockMvc.perform(get("/public/quotes/{token}", token)
                        .with(request -> { request.setRemoteAddr("192.0.2.11"); return request; }))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void deletesOnlyLinksExpiredMoreThanThirtyDaysAgo() throws Exception {
        long id = quote();
        link(id);
        var oldLink = quoteLinks.findFirstByServiceOrderIdOrderByIdDesc(id).orElseThrow();
        oldLink.setExpiresAt(LocalDateTime.now().minusDays(31));
        quoteLinks.save(oldLink);
        link(id);
        var recentLink = quoteLinks.findFirstByServiceOrderIdOrderByIdDesc(id).orElseThrow();
        recentLink.setExpiresAt(LocalDateTime.now().minusDays(29));
        quoteLinks.save(recentLink);
        cleanup.cleanExpired();
        assertThat(quoteLinks.existsById(oldLink.getId())).isFalse();
        assertThat(quoteLinks.existsById(recentLink.getId())).isTrue();
    }

    @Test
    void optOutStillCreatesCopyableLink() throws Exception {
        client.setEmailNotifications(false);
        clientRepository.save(client);
        performAsync(authorized(post("/service-orders/{id}/quote-link", quote())))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.emailSent").value(false))
                .andExpect(jsonPath("$.link").isNotEmpty());
        verifyNoInteractions(emailSender);
    }

    @Test
    void approvesAddendumThroughPublicLink() throws Exception {
        long id = approvedWithPendingPart();
        String token = link(id);
        verify(emailSender).send(eq("maria@example.com"), contains("Aditivo"), contains(token), anyString());
        mockMvc.perform(get("/public/quotes/{token}", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.addendum").value(true))
                .andExpect(jsonPath("$.items[0].pendingApproval").value(false))
                .andExpect(jsonPath("$.items[1].pendingApproval").value(true))
                .andExpect(jsonPath("$.total").value(75));
        for (int attempt = 0; attempt < 2; attempt++) {
            mockMvc.perform(post("/public/quotes/{token}/approve", token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.decision").value("APPROVED"))
                    .andExpect(jsonPath("$.addendum").value(true));
        }
        mockMvc.perform(post("/public/quotes/{token}/reject", token)).andExpect(status().isConflict());
        assertThat(productRepository.findById(product.getId()).orElseThrow().getStockQuantity()).isEqualTo(7);
        mockMvc.perform(authorized(get("/service-orders/{id}", id)))
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.hasPendingAddendum").value(false))
                .andExpect(jsonPath("$.approvedTotal").value(75));
        mockMvc.perform(authorized(get("/service-orders/{id}/decisions", id)))
                .andExpect(jsonPath("$[1].scope").value("ADDENDUM"))
                .andExpect(jsonPath("$[1].channel").value("LINK"));
    }

    @Test
    void rejectsAddendumThroughPublicLink() throws Exception {
        long id = approvedWithPendingPart();
        String token = link(id);
        for (int attempt = 0; attempt < 2; attempt++) {
            mockMvc.perform(post("/public/quotes/{token}/reject", token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.decision").value("REJECTED"));
        }
        mockMvc.perform(post("/public/quotes/{token}/approve", token)).andExpect(status().isConflict());
        mockMvc.perform(authorized(get("/service-orders/{id}", id)))
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.hasPendingAddendum").value(false));
        assertThat(stockMovementRepository.count()).isEqualTo(1);
        assertThat(productRepository.findById(product.getId()).orElseThrow().getStockQuantity()).isEqualTo(8);
    }

    @Test
    void invalidatesExpiredAndChangedAddendumLinks() throws Exception {
        long id = approvedWithPendingPart();
        String token = link(id);
        addPendingPart(id);
        assertInvalid(token);
        String expired = link(id);
        var latest = quoteLinks.findFirstByServiceOrderIdOrderByIdDesc(id).orElseThrow();
        latest.setExpiresAt(LocalDateTime.now().minusDays(1));
        quoteLinks.save(latest);
        assertInvalid(expired);
    }

    @Test
    void readsSnapshotCreatedBeforeAddenda() throws Exception {
        long id = quote();
        String token = link(id);
        var saved = quoteLinks.findFirstByServiceOrderIdOrderByIdDesc(id).orElseThrow();
        var snapshot = (com.fasterxml.jackson.databind.node.ObjectNode) objectMapper.readTree(saved.getSnapshot());
        snapshot.remove("addendum");
        for (var item : snapshot.get("items")) {
            ((com.fasterxml.jackson.databind.node.ObjectNode) item).remove("pendingApproval");
        }
        saved.setSnapshot(objectMapper.writeValueAsString(snapshot));
        quoteLinks.save(saved);

        mockMvc.perform(get("/public/quotes/{token}", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.addendum").value(false))
                .andExpect(jsonPath("$.items[0].pendingApproval").value(false));
        mockMvc.perform(post("/public/quotes/{token}/approve", token))
                .andExpect(status().isOk());
    }

    @Test
    void revokesAddendumLinkWhenDiscountChanges() throws Exception {
        long id = approvedWithPendingPart();
        String token = link(id);
        String body = """
                {"clientId":%d,"vehicleId":%d,"discountAmount":5}
                """.formatted(client.getId(), vehicle.getId());
        mockMvc.perform(authorized(put("/service-orders/{id}", id))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());
        assertInvalid(token);
    }

    @Test
    void doesNotExposeStockOnAddendumApprovalFailure() throws Exception {
        long id = approvedWithPendingPart();
        String token = link(id);
        product.setStockQuantity(0);
        productRepository.save(product);
        mockMvc.perform(post("/public/quotes/{token}/approve", token))
                .andExpect(status().isBadRequest());
        assertThat(stockMovementRepository.count()).isEqualTo(1);
        assertThat(quoteLinks.findFirstByServiceOrderIdOrderByIdDesc(id).orElseThrow().getDecision()).isNull();
        mockMvc.perform(authorized(get("/service-orders/{id}", id)))
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.hasPendingAddendum").value(true));
    }

    private long approvedWithPendingPart() throws Exception {
        long id = quote();
        mockMvc.perform(authorized(post("/service-orders/{id}/approval", id))).andExpect(status().isOk());
        addPendingPart(id);
        return id;
    }

    private void addPendingPart(long id) throws Exception {
        String body = """
                {"type":"PART","productId":%d,"description":"Part","quantity":1,"unitPrice":25}
                """.formatted(product.getId());
        mockMvc.perform(authorized(post("/service-orders/{id}/items", id))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());
    }

    private long quote() throws Exception {
        String body = """
                {"clientId":%d,"vehicleId":%d,"notes":"Nota interna","items":[
                  {"type":"PART","productId":%d,"description":"Óleo","quantity":2,"unitPrice":25}]}
                """.formatted(client.getId(), vehicle.getId(), product.getId());
        String response = mockMvc.perform(authorized(post("/service-orders")).contentType(MediaType.APPLICATION_JSON)
                        .content(body)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("id").asLong();
    }

    private String link(long id) throws Exception {
        String response = performAsync(authorized(post("/service-orders/{id}/quote-link", id)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String url = objectMapper.readTree(response).get("link").asText();
        return url.substring(url.lastIndexOf('/') + 1);
    }

    private void assertInvalid(String token) throws Exception {
        mockMvc.perform(get("/public/quotes/{token}", token))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.message").value("Link inválido ou expirado"));
    }
}

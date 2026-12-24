package com.suaoficina.shared;

import com.suaoficina.IntegrationTest;
import com.suaoficina.auth.PasswordResetToken;
import com.suaoficina.auth.RefreshToken;
import com.suaoficina.category.Category;
import com.suaoficina.client.Client;
import com.suaoficina.payment.Payment;
import com.suaoficina.payment.PaymentMethod;
import com.suaoficina.product.MovementType;
import com.suaoficina.product.Product;
import com.suaoficina.product.StockMovement;
import com.suaoficina.serviceorder.ServiceOrder;
import com.suaoficina.serviceorder.ServiceOrderCancellationRequest;
import com.suaoficina.serviceorder.ServiceOrderDecision;
import com.suaoficina.serviceorder.ServiceOrderDecisionType;
import com.suaoficina.serviceorder.ServiceOrderItem;
import com.suaoficina.serviceorder.ServiceOrderItemRepository;
import com.suaoficina.serviceorder.ServiceOrderItemType;
import com.suaoficina.serviceorder.ServiceOrderStatus;
import com.suaoficina.user.Role;
import com.suaoficina.user.User;
import com.suaoficina.vehicle.Vehicle;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(OutputCaptureExtension.class)
public class RecordDeletionIntegrationTest extends IntegrationTest {

    @Autowired
    private ServiceOrderItemRepository itemRepository;

    private Client client;
    private Vehicle vehicle;
    private Category category;
    private Product product;
    private User target;

    @BeforeEach
    void setUp() {
        client = clientRepository.save(Client.builder().name("Client").build());
        vehicle = vehicleRepository.save(Vehicle.builder().client(client).licensePlate("ABC1234")
                .brand("Honda").model("CG 160").build());
        category = categoryRepository.save(Category.builder().name("Parts").build());
        product = productRepository.save(Product.builder().name("Part").salePrice(BigDecimal.TEN).build());
        target = createUser("target@test.com", Role.OPERADOR);
    }

    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ADMIN", "OPERADOR"})
    void shouldDeleteUnlinkedRecords(Role role) throws Exception {
        User actor = role == Role.ADMIN ? admin : createUser("operator@test.com", role);
        mockMvc.perform(delete("/vehicles/{id}", vehicle.getId()).header("Authorization", bearer(actor)))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/products/{id}", product.getId()).header("Authorization", bearer(actor)))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete("/categories/{id}", category.getId()).header("Authorization", bearer(actor)))
                .andExpect(status().isNoContent());

        assertThat(vehicleRepository.existsById(vehicle.getId())).isFalse();
        assertThat(productRepository.existsById(product.getId())).isFalse();
        assertThat(categoryRepository.existsById(category.getId())).isFalse();
        assertThat(clientRepository.existsById(client.getId())).isTrue();
    }

    @Test
    void shouldAuditSuccessfulDeletions(CapturedOutput output) throws Exception {
        deleteRecord("/vehicles", vehicle.getId()).andExpect(status().isNoContent());
        deleteRecord("/products", product.getId()).andExpect(status().isNoContent());
        deleteRecord("/categories", category.getId()).andExpect(status().isNoContent());
        deleteRecord("/users", target.getId()).andExpect(status().isNoContent());

        String actor = " actor=" + admin.getId();
        assertThat(output.getAll()).contains(
                "event=VEHICLE_DELETED" + actor + " vehicleId=" + vehicle.getId(),
                "event=PRODUCT_DELETED" + actor + " productId=" + product.getId(),
                "event=CATEGORY_DELETED" + actor + " categoryId=" + category.getId(),
                "event=USER_DELETED" + actor + " userId=" + target.getId());
    }

    @Test
    void shouldDeleteUserAndTokens() throws Exception {
        LocalDateTime now = LocalDateTime.now();
        RefreshToken refresh = refreshTokenRepository.save(RefreshToken.builder()
                .userId(target.getId()).tokenId("target-refresh").createdAt(now).expiresAt(now.plusDays(7)).build());
        PasswordResetToken reset = passwordResetTokenRepository.save(PasswordResetToken.builder()
                .userId(target.getId()).tokenHash("target-reset").createdAt(now).expiresAt(now.plusMinutes(30)).build());
        RefreshToken adminRefresh = refreshTokenRepository.save(RefreshToken.builder()
                .userId(admin.getId()).tokenId("admin-refresh").createdAt(now).expiresAt(now.plusDays(7)).build());
        PasswordResetToken adminReset = passwordResetTokenRepository.save(PasswordResetToken.builder()
                .userId(admin.getId()).tokenHash("admin-reset").createdAt(now).expiresAt(now.plusMinutes(30)).build());

        deleteRecord("/users", target.getId()).andExpect(status().isNoContent());

        assertThat(userRepository.existsById(target.getId())).isFalse();
        assertThat(refreshTokenRepository.existsById(refresh.getId())).isFalse();
        assertThat(passwordResetTokenRepository.existsById(reset.getId())).isFalse();
        assertThat(refreshTokenRepository.existsById(adminRefresh.getId())).isTrue();
        assertThat(passwordResetTokenRepository.existsById(adminReset.getId())).isTrue();
    }

    @ParameterizedTest
    @EnumSource(ServiceOrderStatus.class)
    void shouldBlockVehicleWithOrder(ServiceOrderStatus orderStatus) throws Exception {
        ServiceOrder order = saveOrder(admin, orderStatus);
        deleteRecord("/vehicles", vehicle.getId()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Não é possível excluir o veículo: ele possui ordens de serviço ou histórico vinculado. Desative-o em vez de excluir."));
        assertThat(vehicleRepository.existsById(vehicle.getId())).isTrue();
        assertThat(serviceOrderRepository.existsById(order.getId())).isTrue();
    }

    @Test
    void shouldBlockProductWithOrderItem() throws Exception {
        ServiceOrder order = saveOrder(admin, ServiceOrderStatus.QUOTE);
        ServiceOrderItem item = itemRepository.save(ServiceOrderItem.builder().serviceOrder(order)
                .product(product).type(ServiceOrderItemType.PART).description("Part")
                .unitPrice(BigDecimal.TEN).build());

        assertProductConflict();
        assertThat(itemRepository.existsById(item.getId())).isTrue();
    }

    @Test
    void shouldBlockProductWithStockMovement() throws Exception {
        StockMovement movement = stockMovementRepository.save(StockMovement.builder().product(product)
                .user(admin).type(MovementType.IN).quantity(1).previousQuantity(0).newQuantity(1).build());

        assertProductConflict();
        assertThat(stockMovementRepository.existsById(movement.getId())).isTrue();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldBlockCategoryWithProduct(boolean active) throws Exception {
        product.setCategory(category);
        product.setActive(active);
        productRepository.save(product);

        deleteRecord("/categories", category.getId()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Não é possível excluir a categoria: ela possui produtos vinculados. Desative-a em vez de excluir."));
        assertThat(categoryRepository.existsById(category.getId())).isTrue();
    }

    @Test
    void shouldBlockUserWithOrder() throws Exception {
        ServiceOrder order = saveOrder(target, ServiceOrderStatus.QUOTE);

        assertUserConflict();
        assertThat(serviceOrderRepository.existsById(order.getId())).isTrue();
    }

    @Test
    void shouldBlockUserWithResponsibleOrder() throws Exception {
        target.setRole(Role.MECANICO);
        userRepository.save(target);
        ServiceOrder order = saveOrder(admin, ServiceOrderStatus.QUOTE);
        order.setResponsible(target);
        serviceOrderRepository.save(order);

        assertUserConflict();
    }

    @Test
    void shouldBlockUserWithStockMovement() throws Exception {
        stockMovementRepository.save(StockMovement.builder().product(product)
                .user(target).type(MovementType.IN).quantity(1).previousQuantity(0).newQuantity(1).build());

        assertUserConflict();
    }

    @Test
    void shouldBlockUserWithOrderApproval() throws Exception {
        ServiceOrder order = saveOrder(admin, ServiceOrderStatus.QUOTE);
        order.approve(target, LocalDateTime.now());
        serviceOrderRepository.save(order);

        assertUserConflict();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldBlockUserWithPaymentHistory(boolean reversedByTarget) throws Exception {
        ServiceOrder order = saveOrder(admin, ServiceOrderStatus.OPEN);
        LocalDateTime now = LocalDateTime.now();
        Payment payment = Payment.builder().serviceOrder(order).amount(BigDecimal.TEN)
                .method(PaymentMethod.CASH).paidAt(now).user(reversedByTarget ? admin : target).build();
        if (reversedByTarget) {
            payment.reverse(target, "Correction", now);
        }
        paymentRepository.save(payment);

        assertUserConflict();
    }

    @Test
    void shouldBlockUserWithQuoteDecision() throws Exception {
        ServiceOrder order = saveOrder(admin, ServiceOrderStatus.QUOTE);
        serviceOrderDecisionRepository.save(ServiceOrderDecision.builder().serviceOrder(order)
                .decision(ServiceOrderDecisionType.REJECTED).decidedBy(target)
                .decidedAt(LocalDateTime.now()).totalAmount(BigDecimal.TEN).build());

        assertUserConflict();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldBlockUserWithCancellationHistory(boolean decidedByTarget) throws Exception {
        ServiceOrder order = saveOrder(admin, ServiceOrderStatus.OPEN);
        LocalDateTime now = LocalDateTime.now();
        ServiceOrderCancellationRequest request = ServiceOrderCancellationRequest.builder()
                .serviceOrder(order).reason("Cancellation").requestedAt(now)
                .requestedBy(decidedByTarget ? admin : target).build();
        if (decidedByTarget) {
            request.deny(target, now, "Denied");
        }
        cancellationRequestRepository.save(request);

        assertUserConflict();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldBlockUserWithPaymentReversalRequestHistory(boolean decidedByTarget) throws Exception {
        ServiceOrder order = saveOrder(admin, ServiceOrderStatus.COMPLETED);
        LocalDateTime now = LocalDateTime.now();
        Payment payment = paymentRepository.save(Payment.builder().serviceOrder(order).amount(BigDecimal.TEN)
                .method(PaymentMethod.CASH).paidAt(now).user(admin).build());
        com.suaoficina.payment.PaymentReversalApprovalRequest request =
                com.suaoficina.payment.PaymentReversalApprovalRequest.builder()
                        .payment(payment).reason("Correction").requestedAt(now)
                        .requestedBy(decidedByTarget ? admin : target).build();
        if (decidedByTarget) {
            target.setRole(Role.ADMIN);
            userRepository.save(target);
            request.deny(target, now, "Denied");
        }
        reversalRequestRepository.save(request);
        assertUserConflict();
    }

    @Test
    void shouldRejectMechanic() throws Exception {
        User mechanic = createUser("mechanic@test.com", Role.MECANICO);
        mockMvc.perform(delete("/vehicles/{id}", vehicle.getId()).header("Authorization", bearer(mechanic)))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/products/{id}", product.getId()).header("Authorization", bearer(mechanic)))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/categories/{id}", category.getId()).header("Authorization", bearer(mechanic)))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/users/{id}", target.getId()).header("Authorization", bearer(mechanic)))
                .andExpect(status().isForbidden());
    }

    @Test
    void shouldRejectOperatorDeletingUser() throws Exception {
        mockMvc.perform(delete("/users/{id}", admin.getId()).header("Authorization", bearer(target)))
                .andExpect(status().isForbidden());
    }

    @Test
    void shouldRejectSelfDeletion() throws Exception {
        deleteRecord("/users", admin.getId()).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Você não pode excluir o próprio usuário."));
    }

    @Test
    void shouldProtectLastActiveAdminFromPreviouslyAuthenticatedAdmin() throws Exception {
        User previousAdmin = createUser("previous-admin@test.com", Role.ADMIN);
        userRepository.delete(previousAdmin);

        mockMvc.perform(delete("/users/{id}", admin.getId()).with(user(previousAdmin)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Não é possível excluir o último administrador ativo."));
        assertThat(userRepository.existsById(admin.getId())).isTrue();
    }

    @Test
    void shouldAllowDeletingAnotherActiveAdmin() throws Exception {
        User otherAdmin = createUser("other-admin@test.com", Role.ADMIN);
        deleteRecord("/users", otherAdmin.getId()).andExpect(status().isNoContent());
        assertThat(userRepository.existsById(otherAdmin.getId())).isFalse();
        assertThat(userRepository.existsById(admin.getId())).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/vehicles", "/products", "/categories", "/users"})
    void shouldReturnNotFound(String path) throws Exception {
        deleteRecord(path, Long.MAX_VALUE).andExpect(status().isNotFound());
    }

    private ServiceOrder saveOrder(User creator, ServiceOrderStatus orderStatus) {
        return serviceOrderRepository.save(ServiceOrder.builder().client(client).vehicle(vehicle)
                .user(creator).status(orderStatus).build());
    }

    private ResultActions deleteRecord(String path, Long id) throws Exception {
        return mockMvc.perform(authorized(delete(path + "/{id}", id)));
    }

    private void assertProductConflict() throws Exception {
        deleteRecord("/products", product.getId()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Não é possível excluir o produto: ele possui uso em ordens de serviço ou movimentações de estoque. Desative-o em vez de excluir."));
        assertThat(productRepository.existsById(product.getId())).isTrue();
    }

    private void assertUserConflict() throws Exception {
        deleteRecord("/users", target.getId()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Não é possível excluir o usuário: ele possui histórico no sistema. Desative-o em vez de excluir."));
        assertThat(userRepository.existsById(target.getId())).isTrue();
    }
}

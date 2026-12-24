package com.suaoficina.serviceorder;

import com.suaoficina.category.CategoryRepository;
import com.suaoficina.client.Client;
import com.suaoficina.client.ClientRepository;
import com.suaoficina.exception.BusinessException;
import com.suaoficina.exception.ForbiddenOperationException;
import com.suaoficina.exception.ResourceNotFoundException;
import com.suaoficina.payment.PaymentRepository;
import com.suaoficina.product.MovementType;
import com.suaoficina.product.Product;
import com.suaoficina.product.ProductRepository;
import com.suaoficina.product.ProductService;
import com.suaoficina.product.StockMovement;
import com.suaoficina.product.StockMovementRepository;
import com.suaoficina.user.Role;
import com.suaoficina.user.User;
import com.suaoficina.user.UserRepository;
import com.suaoficina.vehicle.Vehicle;
import com.suaoficina.vehicle.VehicleRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ServiceOrderServiceTest {

    private static final Instant NOW = Instant.parse("2026-03-10T12:00:00Z");
    private static final LocalDateTime NOW_LOCAL = LocalDateTime.ofInstant(NOW, ZoneOffset.UTC);

    @Mock
    private ServiceOrderRepository serviceOrderRepository;

    @Mock
    private ServiceOrderItemRepository serviceOrderItemRepository;

    @Mock
    private ClientRepository clientRepository;

    @Mock
    private VehicleRepository vehicleRepository;

    @Mock
    private ProductRepository productRepository;

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private CategoryRepository categoryRepository;

    @Mock
    private StockMovementRepository stockMovementRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private ServiceOrderDecisionRepository decisionRepository;

    @Mock
    private ServiceOrderCancellationRequestRepository cancellationRequestRepository;

    @Mock
    private com.suaoficina.servicecatalog.ServiceCatalogItemRepository serviceCatalogItemRepository;

    private ServiceOrderService serviceOrderService;

    private User user;
    private User adminUser;
    private User operatorUser;
    private Client client;
    private Vehicle vehicle;
    private Product product;
    private ServiceOrder order;

    @BeforeEach
    void setUp() {
        ProductService productService = new ProductService(productRepository, categoryRepository,
                stockMovementRepository, org.mockito.Mockito.mock(com.suaoficina.supplier.SupplierRepository.class));
        serviceOrderService = new ServiceOrderService(serviceOrderRepository, serviceOrderItemRepository,
                clientRepository, vehicleRepository, productRepository, productService, userRepository,
                paymentRepository, decisionRepository, cancellationRequestRepository,
                Clock.fixed(NOW, ZoneOffset.UTC), new com.suaoficina.audit.AuditLogger(org.mockito.Mockito.mock(com.suaoficina.audit.AuditEventWriter.class), java.time.Clock.systemUTC()), mock(QuoteLinkRevocation.class), mock(OrderNotificationService.class), serviceCatalogItemRepository);

        user = User.builder().name("Admin").build();
        user.setId(1L);
        adminUser = User.builder().name("Admin").role(Role.ADMIN).build();
        operatorUser = User.builder().name("Operador").role(Role.OPERADOR).build();

        client = client(1L, true);
        vehicle = vehicle(1L, client, true);

        product = Product.builder()
                .name("Óleo Motor 10W40")
                .salePrice(new BigDecimal("45.00"))
                .stockQuantity(50)
                .active(true)
                .build();
        product.setId(1L);

        order = ServiceOrder.builder()
                .client(client)
                .vehicle(vehicle)
                .user(user)
                .status(ServiceOrderStatus.OPEN)
                .build();
        order.setId(1L);
    }

    @Nested
    @DisplayName("create")
    class Create {

        @Test
        @DisplayName("deve abrir a OS como orçamento, com os totais calculados e sem baixar o estoque")
        void shouldCreateQuoteWithTotalsAndWithoutTouchingStock() {
            stubClientAndVehicle(client, vehicle);
            stubSave();
            when(productRepository.findById(1L)).thenReturn(Optional.of(product));

            ServiceOrderResponse result = serviceOrderService.create(
                    request(1L, 1L, new BigDecimal("10.00"), partItem(1L, 2), serviceItem()), user);

            assertThat(result.status()).isEqualTo(ServiceOrderStatus.QUOTE);
            assertThat(result.partsAmount()).isEqualByComparingTo("90.00");
            assertThat(result.servicesAmount()).isEqualByComparingTo("80.00");
            assertThat(result.totalAmount()).isEqualByComparingTo("160.00");
            assertThat(result.approvedAt()).isNull();
            assertThat(product.getStockQuantity()).isEqualTo(50);
            verifyNoInteractions(stockMovementRepository);
            verify(productRepository, never()).findByIdWithLock(any());
        }

        @Test
        @DisplayName("não deve mexer no estoque com serviço ou peça sem produto")
        void shouldNotTouchStockWithoutProduct() {
            stubClientAndVehicle(client, vehicle);
            stubSave();

            serviceOrderService.create(request(1L, 1L, null, partItem(null, 1), serviceItem()), user);

            verifyNoInteractions(productRepository, stockMovementRepository);
        }

        @Test
        void shouldRejectDiscountOnEmptyOrder() {
            stubClientAndVehicle(client, vehicle);
            assertThatThrownBy(() -> serviceOrderService.create(request(1L, 1L, BigDecimal.TEN), user))
                    .isInstanceOf(BusinessException.class)
                    .hasMessageContaining("Desconto");
        }

        @Test
        @DisplayName("deve recusar cliente inativo")
        void shouldRejectInactiveClient() {
            client.setActive(false);
            when(clientRepository.findById(1L)).thenReturn(Optional.of(client));

            assertThatThrownBy(() -> serviceOrderService.create(request(1L, 1L, null), user))
                    .isInstanceOf(BusinessException.class)
                    .hasMessageContaining("cliente inativo");

            verify(serviceOrderRepository, never()).save(any());
        }

        @Test
        @DisplayName("deve recusar veículo inativo")
        void shouldRejectInactiveVehicle() {
            vehicle.setActive(false);
            stubClientAndVehicle(client, vehicle);

            assertThatThrownBy(() -> serviceOrderService.create(request(1L, 1L, null), user))
                    .isInstanceOf(BusinessException.class)
                    .hasMessageContaining("veículo inativo");

            verify(serviceOrderRepository, never()).save(any());
        }

        @Test
        @DisplayName("deve recusar veículo de outro cliente")
        void shouldRejectVehicleFromAnotherClient() {
            stubClientAndVehicle(client, vehicle(2L, client(2L, true), true));

            assertThatThrownBy(() -> serviceOrderService.create(request(1L, 2L, null), user))
                    .isInstanceOf(BusinessException.class)
                    .hasMessageContaining("não pertence");

            verify(serviceOrderRepository, never()).save(any());
        }

        @Test
        @DisplayName("deve lançar exceção quando o cliente não existe")
        void shouldThrowWhenClientNotFound() {
            when(clientRepository.findById(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> serviceOrderService.create(request(99L, 1L, null), user))
                    .isInstanceOf(ResourceNotFoundException.class);
        }

        @Test
        @DisplayName("deve recusar desconto maior que o subtotal")
        void shouldRejectDiscountAboveSubtotal() {
            stubClientAndVehicle(client, vehicle);
            stubSave();

            assertThatThrownBy(() -> serviceOrderService.create(
                    request(1L, 1L, new BigDecimal("80.01"), serviceItem()), user))
                    .isInstanceOf(BusinessException.class)
                    .hasMessageContaining("Desconto");
        }

        @Test
        @DisplayName("deve abrir OS com o mecânico responsável")
        void shouldCreateOrderWithResponsible() {
            User mechanic = mechanic(5L, true);
            stubClientAndVehicle(client, vehicle);
            stubSave();
            when(userRepository.findById(5L)).thenReturn(Optional.of(mechanic));

            ServiceOrderResponse result = serviceOrderService.create(
                    request(1L, 1L, null).toBuilder().responsibleId(5L).build(), user);

            assertThat(result.responsibleId()).isEqualTo(5L);
            assertThat(result.responsibleName()).isEqualTo("Mecânico");
        }

        @Test
        @DisplayName("deve abrir OS sem responsável quando não é informado")
        void shouldCreateOrderWithoutResponsible() {
            stubClientAndVehicle(client, vehicle);
            stubSave();

            ServiceOrderResponse result = serviceOrderService.create(request(1L, 1L, null), user);

            assertThat(result.responsibleId()).isNull();
            assertThat(result.responsibleName()).isNull();
            verifyNoInteractions(userRepository);
        }

        @Test
        @DisplayName("deve recusar responsável inativo")
        void shouldRejectInactiveResponsible() {
            stubClientAndVehicle(client, vehicle);
            when(userRepository.findById(5L)).thenReturn(Optional.of(mechanic(5L, false)));

            assertThatThrownBy(() -> serviceOrderService.create(
                    request(1L, 1L, null).toBuilder().responsibleId(5L).build(), user))
                    .isInstanceOf(BusinessException.class)
                    .hasMessage("Não é possível indicar um mecânico inativo como responsável");

            verify(serviceOrderRepository, never()).save(any());
        }

        @ParameterizedTest
        @EnumSource(value = Role.class, names = { "ADMIN", "OPERADOR" })
        @DisplayName("deve recusar responsável que não é mecânico")
        void shouldRejectResponsibleWithoutMechanicRole(Role role) {
            User notMechanic = mechanic(5L, true);
            notMechanic.setRole(role);
            stubClientAndVehicle(client, vehicle);
            when(userRepository.findById(5L)).thenReturn(Optional.of(notMechanic));

            assertThatThrownBy(() -> serviceOrderService.create(
                    request(1L, 1L, null).toBuilder().responsibleId(5L).build(), user))
                    .isInstanceOf(BusinessException.class)
                    .hasMessage("O responsável deve ser um usuário com perfil de mecânico");

            verify(serviceOrderRepository, never()).save(any());
        }

        @Test
        @DisplayName("deve lançar exceção quando o responsável não existe")
        void shouldThrowWhenResponsibleNotFound() {
            stubClientAndVehicle(client, vehicle);
            when(userRepository.findById(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> serviceOrderService.create(
                    request(1L, 1L, null).toBuilder().responsibleId(99L).build(), user))
                    .isInstanceOf(ResourceNotFoundException.class);
        }

        @Test
        @DisplayName("deve recusar peça com produto inativo")
        void shouldRejectInactiveProduct() {
            product.setActive(false);
            stubClientAndVehicle(client, vehicle);
            lenient().when(serviceOrderRepository.save(any(ServiceOrder.class))).thenAnswer(i -> i.getArgument(0));
            lenient().when(productRepository.findById(1L)).thenReturn(Optional.of(product));

            assertThatThrownBy(() -> serviceOrderService.create(request(1L, 1L, null, partItem(1L, 1)), user))
                    .isInstanceOf(BusinessException.class)
                    .hasMessageContaining("inativo");

            verifyNoInteractions(stockMovementRepository);
        }
    }

    @Nested
    @DisplayName("update")
    class Update {

        @Test
        @DisplayName("deve atualizar os dados e recalcular o total")
        void shouldUpdateOrderAndRecalculateTotal() {
            order.getItems().add(item(1L, ServiceOrderItemType.SERVICE, null, 1, "80.00"));
            stubOrderForUpdate();
            stubClientAndVehicle(client, vehicle);
            stubSave();

            ServiceOrderResponse result = serviceOrderService.update(1L,
                    request(1L, 1L, new BigDecimal("30.00")).toBuilder()
                            .entryMileage(1500)
                            .notes("Revisão")
                            .build(), user);

            assertThat(result.entryMileage()).isEqualTo(1500);
            assertThat(result.notes()).isEqualTo("Revisão");
            assertThat(result.totalAmount()).isEqualByComparingTo("50.00");
        }

        @ParameterizedTest
        @EnumSource(value = ServiceOrderStatus.class, names = { "WAITING_PARTS", "COMPLETED", "CANCELLED", "REJECTED" })
        @DisplayName("não deve editar OS fora de orçamento, aberta ou em andamento")
        void shouldRejectUpdateWhenNotEditable(ServiceOrderStatus status) {
            order.setStatus(status);
            stubOrderForUpdate();

            assertThatThrownBy(() -> serviceOrderService.update(1L, request(1L, 1L, null), user))
                    .isInstanceOf(BusinessException.class);

            verify(serviceOrderRepository, never()).save(any());
        }

        @Test
        @DisplayName("deve trocar o responsável por outro mecânico ativo")
        void shouldChangeResponsible() {
            order.setResponsible(mechanic(4L, true));
            stubOrderForUpdate();
            stubClientAndVehicle(client, vehicle);
            stubSave();
            when(userRepository.findById(5L)).thenReturn(Optional.of(mechanic(5L, true)));

            ServiceOrderResponse result = serviceOrderService.update(1L,
                    request(1L, 1L, null).toBuilder().responsibleId(5L).build(), adminUser);

            assertThat(result.responsibleId()).isEqualTo(5L);
        }

        @Test
        @DisplayName("deve limpar o responsável quando não é informado")
        void shouldClearResponsible() {
            order.setResponsible(mechanic(4L, true));
            stubOrderForUpdate();
            stubClientAndVehicle(client, vehicle);
            stubSave();

            ServiceOrderResponse result = serviceOrderService.update(1L, request(1L, 1L, null), adminUser);

            assertThat(result.responsibleId()).isNull();
            assertThat(result.responsibleName()).isNull();
        }

        @Test
        @DisplayName("deve manter o responsável que foi desativado depois")
        void shouldKeepResponsibleDeactivatedLater() {
            order.setResponsible(mechanic(4L, false));
            stubOrderForUpdate();
            stubClientAndVehicle(client, vehicle);
            stubSave();

            ServiceOrderResponse result = serviceOrderService.update(1L,
                    request(1L, 1L, null).toBuilder().responsibleId(4L).build(), adminUser);

            assertThat(result.responsibleId()).isEqualTo(4L);
            verifyNoInteractions(userRepository);
        }

        @Test
        @DisplayName("não deve passar a OS para um responsável inativo")
        void shouldRejectChangingToInactiveResponsible() {
            order.setResponsible(mechanic(4L, true));
            stubOrderForUpdate();
            stubClientAndVehicle(client, vehicle);
            when(userRepository.findById(5L)).thenReturn(Optional.of(mechanic(5L, false)));

            assertThatThrownBy(() -> serviceOrderService.update(1L,
                    request(1L, 1L, null).toBuilder().responsibleId(5L).build(), adminUser))
                    .isInstanceOf(BusinessException.class)
                    .hasMessage("Não é possível indicar um mecânico inativo como responsável");

            assertThat(order.getResponsible().getId()).isEqualTo(4L);
            verify(serviceOrderRepository, never()).save(any());
        }

        @Test
        @DisplayName("não deve passar a OS para um responsável que não é mecânico")
        void shouldRejectChangingToNonMechanic() {
            User operator = mechanic(5L, true);
            operator.setRole(Role.OPERADOR);
            stubOrderForUpdate();
            stubClientAndVehicle(client, vehicle);
            when(userRepository.findById(5L)).thenReturn(Optional.of(operator));

            assertThatThrownBy(() -> serviceOrderService.update(1L,
                    request(1L, 1L, null).toBuilder().responsibleId(5L).build(), adminUser))
                    .isInstanceOf(BusinessException.class)
                    .hasMessage("O responsável deve ser um usuário com perfil de mecânico");
        }

        @Test
        @DisplayName("deve recusar veículo de outro cliente")
        void shouldRejectVehicleFromAnotherClient() {
            stubOrderForUpdate();
            stubClientAndVehicle(client, vehicle(2L, client(2L, true), true));

            assertThatThrownBy(() -> serviceOrderService.update(1L, request(1L, 2L, null), user))
                    .isInstanceOf(BusinessException.class)
                    .hasMessageContaining("não pertence");

            verify(serviceOrderRepository, never()).save(any());
        }

        @Test
        @DisplayName("não deve passar a OS para um cliente inativo")
        void shouldRejectChangingToInactiveClient() {
            Client inactive = client(2L, false);
            Vehicle otherVehicle = vehicle(2L, inactive, true);
            stubOrderForUpdate();
            lenient().when(clientRepository.findById(2L)).thenReturn(Optional.of(inactive));
            lenient().when(vehicleRepository.findById(2L)).thenReturn(Optional.of(otherVehicle));

            assertThatThrownBy(() -> serviceOrderService.update(1L, request(2L, 2L, null), user))
                    .isInstanceOf(BusinessException.class)
                    .hasMessageContaining("inativo");

            verify(serviceOrderRepository, never()).save(any());
        }

        @Test
        @DisplayName("não deve passar a OS para um veículo inativo")
        void shouldRejectChangingToInactiveVehicle() {
            Vehicle inactive = vehicle(2L, client, false);
            stubOrderForUpdate();
            lenient().when(clientRepository.findById(1L)).thenReturn(Optional.of(client));
            lenient().when(vehicleRepository.findById(2L)).thenReturn(Optional.of(inactive));

            assertThatThrownBy(() -> serviceOrderService.update(1L, request(1L, 2L, null), user))
                    .isInstanceOf(BusinessException.class)
                    .hasMessageContaining("inativo");

            verify(serviceOrderRepository, never()).save(any());
        }

        @ParameterizedTest
        @CsvSource({ "true, false", "false, true", "false, false" })
        @DisplayName("deve salvar OS cujo cliente ou veículo foi inativado depois")
        void shouldSaveOrderWhoseClientOrVehicleWasDeactivatedLater(boolean clientActive, boolean vehicleActive) {
            client.setActive(clientActive);
            vehicle.setActive(vehicleActive);
            stubOrderForUpdate();
            stubClientAndVehicle(client, vehicle);
            stubSave();

            ServiceOrderResponse result = serviceOrderService.update(1L,
                    request(1L, 1L, null).toBuilder().notes("Atualizada").build(), user);

            assertThat(result.notes()).isEqualTo("Atualizada");
        }

        @Test
        @DisplayName("deve comparar os ids pelo valor, não pela referência")
        void shouldCompareIdsByValue() {
            order.setClient(client(1000L, false));
            order.setVehicle(vehicle(1000L, order.getClient(), false));
            Client foundClient = client(1000L, false);
            stubOrderForUpdate();
            stubClientAndVehicle(foundClient, vehicle(1000L, foundClient, false));
            stubSave();

            assertThatCode(() -> serviceOrderService.update(1L, request(1000L, 1000L, null), user))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("deve atualizar a OS para um veículo cujo dono foi alterado")
        void shouldUpdateServiceOrderForVehicleWhoseOwnerChanged() {
            Client other = client(12L, true);

            stubClientAndVehicle(client, vehicle);
            stubOrderForUpdate();
            vehicle.setClient(other);
            stubSave();

            assertThatCode(
                    () -> serviceOrderService.update(order.getId(), request(client.getId(), vehicle.getId(), null), user))
                    .doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("addItem")
    class AddItem {

        @Test
        @DisplayName("deve adicionar peça, baixar o estoque e recalcular o total")
        void shouldAddPartAndDeductStock() {
            stubOrderForUpdate();
            stubSave();
            when(productRepository.findByIdWithLock(1L)).thenReturn(Optional.of(product));
            when(stockMovementRepository.save(any(StockMovement.class))).thenAnswer(i -> i.getArgument(0));

            ServiceOrderResponse result = serviceOrderService.addItem(1L, partItem(1L, 3), user);

            assertThat(result.items()).hasSize(1);
            assertThat(result.totalAmount()).isEqualByComparingTo("135.00");
            assertStockMovement(MovementType.OUT, 3, order);
        }

        @ParameterizedTest
        @EnumSource(value = ServiceOrderStatus.class, names = { "WAITING_PARTS", "COMPLETED", "CANCELLED", "REJECTED" })
        @DisplayName("não deve adicionar item fora de orçamento, aberta ou em andamento")
        void shouldRejectItemWhenNotEditable(ServiceOrderStatus status) {
            order.setStatus(status);
            stubOrderForUpdate();

            assertThatThrownBy(() -> serviceOrderService.addItem(1L, partItem(1L, 1), user))
                    .isInstanceOf(BusinessException.class);

            verifyNoInteractions(stockMovementRepository);
        }

        @Test
        @DisplayName("deve recusar peça com produto inativo")
        void shouldRejectInactiveProduct() {
            product.setActive(false);
            stubOrderForUpdate();
            when(productRepository.findByIdWithLock(1L)).thenReturn(Optional.of(product));

            assertThatThrownBy(() -> serviceOrderService.addItem(1L, partItem(1L, 1), user))
                    .isInstanceOf(BusinessException.class)
                    .hasMessageContaining("inativo");

            assertThat(order.getItems()).isEmpty();
            verifyNoInteractions(stockMovementRepository);
        }
    }

    @Nested
    @DisplayName("alterações por mecânico")
    class MechanicChanges {

        private User responsible;

        @BeforeEach
        void setUpResponsible() {
            responsible = mechanic(5L, true);
            order.setStatus(ServiceOrderStatus.IN_PROGRESS);
            stubOrderForUpdate();
        }

        @Test
        @DisplayName("deve permitir ao responsável adicionar item e mudar o status")
        void shouldAllowResponsibleToChangeOrder() {
            order.setResponsible(responsible);
            stubSave();

            serviceOrderService.addItem(1L, serviceItem(), responsible);
            ServiceOrderResponse result = serviceOrderService.changeStatus(1L, ServiceOrderStatus.COMPLETED,
                    responsible);

            assertThat(result.status()).isEqualTo(ServiceOrderStatus.COMPLETED);
        }

        @Test
        @DisplayName("não deve permitir a outro mecânico adicionar item, remover item nem mudar o status")
        void shouldForbidAnotherMechanic() {
            order.setResponsible(mechanic(6L, true));

            assertThatThrownBy(() -> serviceOrderService.addItem(1L, serviceItem(), responsible))
                    .isInstanceOf(ForbiddenOperationException.class)
                    .hasMessage("Apenas o mecânico responsável pode alterar esta OS");
            assertThatThrownBy(() -> serviceOrderService.removeItem(1L, 1L, responsible))
                    .isInstanceOf(ForbiddenOperationException.class);
            assertThatThrownBy(() -> serviceOrderService.changeStatus(1L, ServiceOrderStatus.CANCELLED, responsible))
                    .isInstanceOf(ForbiddenOperationException.class);

            verify(serviceOrderRepository, never()).save(any());
        }

        @Test
        @DisplayName("não deve permitir ao mecânico alterar OS sem responsável")
        void shouldForbidMechanicOnUnassignedOrder() {
            assertThatThrownBy(() -> serviceOrderService.addItem(1L, serviceItem(), responsible))
                    .isInstanceOf(ForbiddenOperationException.class);

            verify(serviceOrderRepository, never()).save(any());
        }

        @ParameterizedTest
        @EnumSource(value = Role.class, names = { "ADMIN", "OPERADOR" })
        @DisplayName("deve permitir a admin e operador alterar OS de qualquer responsável")
        void shouldAllowAdminAndOperatorOnAnyOrder(Role role) {
            order.setResponsible(mechanic(6L, true));
            stubSave();
            User staff = User.builder().name("Equipe").role(role).build();
            staff.setId(9L);

            ServiceOrderResponse result = serviceOrderService.addItem(1L, serviceItem(), staff);

            assertThat(result.items()).hasSize(1);
        }
    }

    @Nested
    @DisplayName("removeItem")
    class RemoveItem {

        @ParameterizedTest
        @CsvSource({ "true", "false" })
        @DisplayName("deve remover peça e estornar o estoque, mesmo com o produto inativado depois")
        void shouldRemovePartAndRestoreStock(boolean productActive) {
            product.setActive(productActive);
            ServiceOrderItem part = item(10L, ServiceOrderItemType.PART, product, 2, "45.00");
            order.getItems().add(part);
            stubOrderForUpdate();
            stubSave();
            when(productRepository.findByIdWithLock(1L)).thenReturn(Optional.of(product));
            when(stockMovementRepository.save(any(StockMovement.class))).thenAnswer(i -> i.getArgument(0));

            ServiceOrderResponse result = serviceOrderService.removeItem(1L, 10L, user);

            assertThat(result.items()).isEmpty();
            assertThat(result.totalAmount()).isEqualByComparingTo("0");
            assertStockMovement(MovementType.IN, 2, order);
            verify(serviceOrderItemRepository).delete(part);
        }

        @Test
        @DisplayName("deve lançar exceção quando o item não é da OS")
        void shouldThrowWhenItemNotFound() {
            stubOrderForUpdate();

            assertThatThrownBy(() -> serviceOrderService.removeItem(1L, 99L, user))
                    .isInstanceOf(ResourceNotFoundException.class);

            verifyNoInteractions(stockMovementRepository);
        }
    }

    @Nested
    @DisplayName("changeStatus")
    class ChangeStatus {

        @ParameterizedTest
        @CsvSource({
                "QUOTE, CANCELLED",
                "OPEN, IN_PROGRESS",
                "OPEN, CANCELLED",
                "IN_PROGRESS, WAITING_PARTS",
                "IN_PROGRESS, COMPLETED",
                "IN_PROGRESS, CANCELLED",
                "WAITING_PARTS, IN_PROGRESS",
                "WAITING_PARTS, CANCELLED" })
        @DisplayName("deve permitir as transições válidas")
        void shouldAllowValidTransitions(ServiceOrderStatus current, ServiceOrderStatus target) {
            order.setStatus(current);
            order.getItems().add(item(11L, ServiceOrderItemType.SERVICE, null, 1, "80.00"));
            stubOrderForUpdate();
            stubSave();

            ServiceOrderResponse result = serviceOrderService.changeStatus(1L, target, user);

            assertThat(result.status()).isEqualTo(target);
        }

        @ParameterizedTest
        @CsvSource({
                "QUOTE, OPEN",
                "QUOTE, REJECTED",
                "QUOTE, IN_PROGRESS",
                "QUOTE, COMPLETED",
                "QUOTE, QUOTE",
                "OPEN, QUOTE",
                "IN_PROGRESS, QUOTE",
                "WAITING_PARTS, QUOTE",
                "REJECTED, OPEN",
                "REJECTED, QUOTE",
                "REJECTED, CANCELLED",
                "CANCELLED, QUOTE",
                "OPEN, REJECTED",
                "OPEN, COMPLETED",
                "OPEN, WAITING_PARTS",
                "WAITING_PARTS, COMPLETED",
                "IN_PROGRESS, OPEN",
                "COMPLETED, CANCELLED",
                "CANCELLED, OPEN" })
        @DisplayName("deve recusar as transições inválidas")
        void shouldRejectInvalidTransitions(ServiceOrderStatus current, ServiceOrderStatus target) {
            order.setStatus(current);
            stubOrderForUpdate();

            assertThatThrownBy(() -> serviceOrderService.changeStatus(1L, target, user))
                    .isInstanceOf(BusinessException.class);

            verify(serviceOrderRepository, never()).save(any());
        }

        @ParameterizedTest
        @CsvSource({ ", 1500, 1500", "1000, 1500, 1500", "2000, 1500, 2000" })
        @DisplayName("ao concluir, deve registrar a data e nunca diminuir a quilometragem do veículo")
        void shouldSetCompletionDateAndUpdateMileage(Integer current, Integer entry, Integer expected) {
            vehicle.setCurrentMileage(current);
            order.setEntryMileage(entry);
            order.setStatus(ServiceOrderStatus.IN_PROGRESS);
            order.getItems().add(item(11L, ServiceOrderItemType.SERVICE, null, 1, "80.00"));
            stubOrderForUpdate();
            stubSave();

            ServiceOrderResponse result = serviceOrderService.changeStatus(1L, ServiceOrderStatus.COMPLETED, user);

            assertThat(result.completedAt()).isNotNull();
            assertThat(vehicle.getCurrentMileage()).isEqualTo(expected);
        }

        @Test
        @DisplayName("não deve concluir uma OS sem itens e deve mantê-la em andamento")
        void shouldRejectCompletingOrderWithoutItems() {
            vehicle.setCurrentMileage(1000);
            order.setEntryMileage(1500);
            order.setStatus(ServiceOrderStatus.IN_PROGRESS);
            stubOrderForUpdate();

            assertThatThrownBy(() -> serviceOrderService.changeStatus(1L, ServiceOrderStatus.COMPLETED, user))
                    .isInstanceOf(BusinessException.class)
                    .hasMessage("Não é possível concluir uma OS sem itens");

            assertThat(order.getStatus()).isEqualTo(ServiceOrderStatus.IN_PROGRESS);
            assertThat(order.getCompletedAt()).isNull();
            assertThat(vehicle.getCurrentMileage()).isEqualTo(1000);
            verify(serviceOrderRepository, never()).save(any());
        }

        @ParameterizedTest
        @EnumSource(value = ServiceOrderStatus.class, names = { "QUOTE", "OPEN", "IN_PROGRESS", "WAITING_PARTS" })
        @DisplayName("deve permitir cancelar uma OS sem itens")
        void shouldAllowCancellingOrderWithoutItems(ServiceOrderStatus current) {
            order.setStatus(current);
            stubOrderForUpdate();
            stubSave();

            ServiceOrderResponse result = serviceOrderService.changeStatus(1L, ServiceOrderStatus.CANCELLED, user);

            assertThat(result.status()).isEqualTo(ServiceOrderStatus.CANCELLED);
        }

        @ParameterizedTest
        @CsvSource({ "true", "false" })
        @DisplayName("ao cancelar, deve estornar as peças, mesmo com o produto inativado depois")
        void shouldRestoreStockOnCancel(boolean productActive) {
            product.setActive(productActive);
            order.getItems().add(item(10L, ServiceOrderItemType.PART, product, 2, "45.00"));
            order.getItems().add(item(11L, ServiceOrderItemType.SERVICE, null, 1, "80.00"));
            stubOrderForUpdate();
            stubSave();
            when(productRepository.findByIdWithLock(1L)).thenReturn(Optional.of(product));
            when(stockMovementRepository.save(any(StockMovement.class))).thenAnswer(i -> i.getArgument(0));

            serviceOrderService.changeStatus(1L, ServiceOrderStatus.CANCELLED, user);

            assertStockMovement(MovementType.IN, 2, order);
        }
    }

    @Nested
    @DisplayName("orçamento")
    class Quote {

        @BeforeEach
        void setUpQuote() {
            order.setStatus(ServiceOrderStatus.QUOTE);
            stubOrderForUpdate();
        }

        @Test
        @DisplayName("deve adicionar peça ao orçamento sem baixar o estoque e guardar o custo do momento")
        void shouldAddPartWithoutTouchingStock() {
            product.setCostPrice(new BigDecimal("20.00"));
            stubSave();
            when(productRepository.findById(1L)).thenReturn(Optional.of(product));

            ServiceOrderResponse result = serviceOrderService.addItem(1L, partItem(1L, 3), user);

            assertThat(result.status()).isEqualTo(ServiceOrderStatus.QUOTE);
            assertThat(result.totalAmount()).isEqualByComparingTo("135.00");
            assertThat(order.getItems().get(0).getUnitCost()).isEqualByComparingTo("20.00");
            assertThat(product.getStockQuantity()).isEqualTo(50);
            verifyNoInteractions(stockMovementRepository);
            verify(productRepository, never()).findByIdWithLock(any());
        }

        @Test
        @DisplayName("deve recusar peça com produto inativo no orçamento")
        void shouldRejectInactiveProduct() {
            product.setActive(false);
            when(productRepository.findById(1L)).thenReturn(Optional.of(product));

            assertThatThrownBy(() -> serviceOrderService.addItem(1L, partItem(1L, 1), user))
                    .isInstanceOf(BusinessException.class)
                    .hasMessageContaining("inativo");

            assertThat(order.getItems()).isEmpty();
        }

        @Test
        @DisplayName("deve remover peça do orçamento sem estornar o estoque")
        void shouldRemovePartWithoutTouchingStock() {
            order.getItems().add(item(10L, ServiceOrderItemType.PART, product, 2, "45.00"));
            stubSave();

            ServiceOrderResponse result = serviceOrderService.removeItem(1L, 10L, user);

            assertThat(result.items()).isEmpty();
            assertThat(result.status()).isEqualTo(ServiceOrderStatus.QUOTE);
            verifyNoInteractions(stockMovementRepository);
        }

        @Test
        @DisplayName("deve atualizar o orçamento sem mexer no estoque")
        void shouldUpdateQuoteWithoutTouchingStock() {
            order.getItems().add(item(10L, ServiceOrderItemType.PART, product, 2, "45.00"));
            stubClientAndVehicle(client, vehicle);
            stubSave();

            ServiceOrderResponse result = serviceOrderService.update(1L,
                    request(1L, 1L, new BigDecimal("10.00")), user);

            assertThat(result.status()).isEqualTo(ServiceOrderStatus.QUOTE);
            assertThat(result.totalAmount()).isEqualByComparingTo("80.00");
            verifyNoInteractions(stockMovementRepository);
        }

        @Test
        @DisplayName("deve cancelar o orçamento sem estornar o estoque")
        void shouldCancelQuoteWithoutTouchingStock() {
            order.getItems().add(item(10L, ServiceOrderItemType.PART, product, 2, "45.00"));
            stubSave();

            ServiceOrderResponse result = serviceOrderService.changeStatus(1L, ServiceOrderStatus.CANCELLED, user);

            assertThat(result.status()).isEqualTo(ServiceOrderStatus.CANCELLED);
            verifyNoInteractions(stockMovementRepository, productRepository);
        }

        @ParameterizedTest
        @EnumSource(value = ServiceOrderStatus.class, names = { "OPEN", "REJECTED" })
        @DisplayName("não deve aprovar nem recusar o orçamento pela troca de status")
        void shouldRefuseDecisionThroughStatusChange(ServiceOrderStatus target) {
            assertThatThrownBy(() -> serviceOrderService.changeStatus(1L, target, adminUser))
                    .isInstanceOf(BusinessException.class)
                    .hasMessage("Para aprovar ou recusar o orçamento, use as ações de aprovação e recusa");

            assertThat(order.getStatus()).isEqualTo(ServiceOrderStatus.QUOTE);
            verify(serviceOrderRepository, never()).save(any());
        }

        @Test
        @DisplayName("deve permitir ao mecânico responsável editar o orçamento, mas não cancelá-lo diretamente")
        void shouldAllowResponsibleMechanicToEditButNotCancelQuote() {
            User responsible = mechanic(5L, true);
            order.setResponsible(responsible);
            stubSave();

            ServiceOrderResponse edited = serviceOrderService.addItem(1L, serviceItem(), responsible);

            assertThat(edited.items()).hasSize(1);
            assertThatThrownBy(() -> serviceOrderService.changeStatus(1L, ServiceOrderStatus.CANCELLED, responsible))
                    .isInstanceOf(ForbiddenOperationException.class)
                    .hasMessage("O mecânico não pode cancelar a OS diretamente; solicite o cancelamento informando o motivo");
            assertThat(order.getStatus()).isEqualTo(ServiceOrderStatus.QUOTE);
        }
    }

    @Nested
    @DisplayName("approve")
    class Approve {

        private Product second;

        @BeforeEach
        void setUpApproval() {
            second = Product.builder().name("Filtro").salePrice(new BigDecimal("30.00")).stockQuantity(5)
                    .active(true).build();
            second.setId(2L);
            order.setStatus(ServiceOrderStatus.QUOTE);
            order.getItems().add(item(10L, ServiceOrderItemType.PART, product, 2, "45.00"));
            order.getItems().add(item(11L, ServiceOrderItemType.PART, second, 1, "30.00"));
            order.getItems().add(item(12L, ServiceOrderItemType.SERVICE, null, 1, "80.00"));
            order.setDiscountAmount(new BigDecimal("10.00"));
            order.setTotalAmount(new BigDecimal("190.00"));
            stubOrderForUpdate();
        }

        @Test
        @DisplayName("deve baixar o estoque das peças, registrar quem, quando e o total, e abrir a OS")
        void shouldTakeStockAndRecordApproval() {
            stubSave();
            stubProducts();

            ServiceOrderResponse result = serviceOrderService.approve(1L, operatorUser);

            assertThat(result.status()).isEqualTo(ServiceOrderStatus.OPEN);
            assertThat(result.approvedAt()).isEqualTo(NOW_LOCAL);
            assertThat(result.approvedByUserName()).isEqualTo("Operador");
            assertThat(result.approvedTotal()).isEqualByComparingTo("190.00");
            assertThat(product.getStockQuantity()).isEqualTo(48);
            assertThat(second.getStockQuantity()).isEqualTo(4);
            ArgumentCaptor<StockMovement> movements = ArgumentCaptor.forClass(StockMovement.class);
            verify(stockMovementRepository, times(2)).save(movements.capture());
            assertThat(movements.getAllValues()).allSatisfy(movement -> {
                assertThat(movement.getType()).isEqualTo(MovementType.OUT);
                assertThat(movement.getServiceOrder()).isSameAs(order);
                assertThat(movement.getReason()).isEqualTo("Saída automática - OS #1 aprovada");
            });
        }

        @Test
        @DisplayName("deve guardar a decisão no histórico com o total do momento")
        void shouldSaveDecision() {
            stubSave();
            stubProducts();

            serviceOrderService.approve(1L, operatorUser);

            ArgumentCaptor<ServiceOrderDecision> decision = ArgumentCaptor.forClass(ServiceOrderDecision.class);
            verify(decisionRepository).save(decision.capture());
            assertThat(decision.getValue().getDecision()).isEqualTo(ServiceOrderDecisionType.APPROVED);
            assertThat(decision.getValue().getDecidedBy()).isSameAs(operatorUser);
            assertThat(decision.getValue().getDecidedAt()).isEqualTo(NOW_LOCAL);
            assertThat(decision.getValue().getTotalAmount()).isEqualByComparingTo("190.00");
            assertThat(decision.getValue().getReason()).isNull();
        }

        @Test
        @DisplayName("não deve aprovar quando falta estoque de qualquer peça")
        void shouldRejectApprovalWithInsufficientStock() {
            second.setStockQuantity(0);
            stubProducts();

            assertThatThrownBy(() -> serviceOrderService.approve(1L, operatorUser))
                    .isInstanceOf(BusinessException.class)
                    .hasMessage("Estoque insuficiente. Disponível: 0");

            assertThat(order.getStatus()).isEqualTo(ServiceOrderStatus.QUOTE);
            assertThat(order.isApproved()).isFalse();
            verify(decisionRepository, never()).save(any());
            verify(serviceOrderRepository, never()).save(any());
        }

        @Test
        @DisplayName("deve aprovar orçamento só com serviços sem mexer no estoque")
        void shouldApproveQuoteWithOnlyServices() {
            order.getItems().clear();
            order.getItems().add(item(12L, ServiceOrderItemType.SERVICE, null, 1, "80.00"));
            order.getItems().add(item(13L, ServiceOrderItemType.PART, null, 1, "20.00"));
            stubSave();

            ServiceOrderResponse result = serviceOrderService.approve(1L, adminUser);

            assertThat(result.status()).isEqualTo(ServiceOrderStatus.OPEN);
            verifyNoInteractions(stockMovementRepository, productRepository);
        }

        @Test
        @DisplayName("deve aprovar orçamento sem itens com total zero, sem mexer no estoque")
        void shouldApproveQuoteWithoutItems() {
            order.getItems().clear();
            order.setTotalAmount(BigDecimal.ZERO);
            stubSave();

            ServiceOrderResponse result = serviceOrderService.approve(1L, operatorUser);

            assertThat(result.status()).isEqualTo(ServiceOrderStatus.OPEN);
            assertThat(result.approvedTotal()).isEqualByComparingTo("0");
            verifyNoInteractions(stockMovementRepository, productRepository);
            ArgumentCaptor<ServiceOrderDecision> decision = ArgumentCaptor.forClass(ServiceOrderDecision.class);
            verify(decisionRepository).save(decision.capture());
            assertThat(decision.getValue().getDecision()).isEqualTo(ServiceOrderDecisionType.APPROVED);
            assertThat(decision.getValue().getTotalAmount()).isEqualByComparingTo("0");
        }

        @ParameterizedTest
        @EnumSource(value = ServiceOrderStatus.class, names = { "QUOTE" }, mode = EnumSource.Mode.EXCLUDE)
        @DisplayName("não deve aprovar OS que não está em orçamento")
        void shouldRejectApprovalOutsideQuote(ServiceOrderStatus status) {
            order.setStatus(status);

            assertThatThrownBy(() -> serviceOrderService.approve(1L, operatorUser))
                    .isInstanceOf(BusinessException.class)
                    .hasMessage("Só pode ser aprovada uma OS com status ORÇAMENTO");

            verifyNoInteractions(stockMovementRepository, decisionRepository);
        }

        private void stubProducts() {
            when(productRepository.findByIdWithLock(1L)).thenReturn(Optional.of(product));
            when(productRepository.findByIdWithLock(2L)).thenReturn(Optional.of(second));
            when(stockMovementRepository.save(any(StockMovement.class))).thenAnswer(i -> i.getArgument(0));
        }
    }

    @Nested
    @DisplayName("aprovação e recusa de OS inexistente")
    class DecisionOnMissingOrder {

        @Test
        @DisplayName("deve lançar exceção ao aprovar ou recusar uma OS que não existe")
        void shouldThrowWhenOrderNotFound() {
            when(serviceOrderRepository.findByIdWithLock(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> serviceOrderService.approve(99L, operatorUser))
                    .isInstanceOf(ResourceNotFoundException.class);
            assertThatThrownBy(() -> serviceOrderService.reject(99L, null, operatorUser))
                    .isInstanceOf(ResourceNotFoundException.class);
            verifyNoInteractions(decisionRepository, stockMovementRepository);
        }
    }

    @Nested
    @DisplayName("reject")
    class Reject {

        @BeforeEach
        void setUpRejection() {
            order.setStatus(ServiceOrderStatus.QUOTE);
            order.getItems().add(item(10L, ServiceOrderItemType.PART, product, 2, "45.00"));
            order.setTotalAmount(new BigDecimal("90.00"));
            stubOrderForUpdate();
        }

        @Test
        @DisplayName("deve recusar o orçamento, guardar a decisão com o motivo e não mexer no estoque")
        void shouldRejectQuote() {
            stubSave();

            ServiceOrderResponse result = serviceOrderService.reject(1L, "Cliente achou caro", operatorUser);

            assertThat(result.status()).isEqualTo(ServiceOrderStatus.REJECTED);
            assertThat(result.approvedAt()).isNull();
            ArgumentCaptor<ServiceOrderDecision> decision = ArgumentCaptor.forClass(ServiceOrderDecision.class);
            verify(decisionRepository).save(decision.capture());
            assertThat(decision.getValue().getDecision()).isEqualTo(ServiceOrderDecisionType.REJECTED);
            assertThat(decision.getValue().getDecidedBy()).isSameAs(operatorUser);
            assertThat(decision.getValue().getDecidedAt()).isEqualTo(NOW_LOCAL);
            assertThat(decision.getValue().getTotalAmount()).isEqualByComparingTo("90.00");
            assertThat(decision.getValue().getReason()).isEqualTo("Cliente achou caro");
            verifyNoInteractions(stockMovementRepository, productRepository);
        }

        @Test
        @DisplayName("deve recusar o orçamento sem motivo")
        void shouldRejectQuoteWithoutReason() {
            stubSave();

            serviceOrderService.reject(1L, null, operatorUser);

            ArgumentCaptor<ServiceOrderDecision> decision = ArgumentCaptor.forClass(ServiceOrderDecision.class);
            verify(decisionRepository).save(decision.capture());
            assertThat(decision.getValue().getReason()).isNull();
        }

        @ParameterizedTest
        @EnumSource(value = ServiceOrderStatus.class, names = { "QUOTE" }, mode = EnumSource.Mode.EXCLUDE)
        @DisplayName("não deve recusar OS que não está em orçamento")
        void shouldRejectOutsideQuote(ServiceOrderStatus status) {
            order.setStatus(status);

            assertThatThrownBy(() -> serviceOrderService.reject(1L, null, operatorUser))
                    .isInstanceOf(BusinessException.class)
                    .hasMessage("Só pode ser recusada uma OS com status ORÇAMENTO");

            verifyNoInteractions(decisionRepository);
        }
    }

    @Nested
    @DisplayName("alterações depois da aprovação")
    class AfterApproval {

        private User approver;

        @BeforeEach
        void setUpApprovedOrder() {
            approver = User.builder().name("Operador").role(Role.OPERADOR).build();
            approver.setId(7L);
            order.getItems().add(item(10L, ServiceOrderItemType.PART, product, 2, "45.00"));
            order.getItems().add(item(12L, ServiceOrderItemType.SERVICE, null, 1, "80.00"));
            order.setServicesAmount(new BigDecimal("80.00"));
            order.setPartsAmount(new BigDecimal("90.00"));
            order.setTotalAmount(new BigDecimal("170.00"));
            order.approve(approver, NOW_LOCAL);
            order.setStatus(ServiceOrderStatus.IN_PROGRESS);
            product.setStockQuantity(48);
            stubOrderForUpdate();
            lenient().when(serviceOrderRepository.save(any(ServiceOrder.class))).thenAnswer(i -> i.getArgument(0));
            lenient().when(productRepository.findByIdWithLock(1L)).thenReturn(Optional.of(product));
            lenient().when(stockMovementRepository.save(any(StockMovement.class))).thenAnswer(i -> i.getArgument(0));
        }

        @Test
        @DisplayName("deve adicionar item pendente preservando aprovacao")
        void shouldAddPendingItem() {
            ServiceOrderResponse result = serviceOrderService.addItem(1L, serviceItem(), user);

            assertThat(result.status()).isEqualTo(ServiceOrderStatus.IN_PROGRESS);
            assertThat(result.approvedAt()).isEqualTo(NOW_LOCAL);
            assertThat(result.approvedTotal()).isEqualByComparingTo("170");
            assertThat(result.pendingAddendumTotal()).isEqualByComparingTo("80");
            assertThat(result.hasPendingAddendum()).isTrue();
            assertThat(result.items().getLast().pendingApproval()).isTrue();
            assertThat(product.getStockQuantity()).isEqualTo(48);
            verifyNoInteractions(stockMovementRepository);
        }

        @Test
        @DisplayName("deve adicionar peca pendente sem baixar estoque")
        void shouldNotTakeStockForPartAddedAfterApproval() {
            when(productRepository.findById(1L)).thenReturn(Optional.of(product));

            ServiceOrderResponse result = serviceOrderService.addItem(1L, partItem(1L, 3), user);

            assertThat(result.items()).hasSize(3);
            assertThat(product.getStockQuantity()).isEqualTo(48);
            assertThat(result.items().getLast().pendingApproval()).isTrue();
            verifyNoInteractions(stockMovementRepository);
        }

        @Test
        @DisplayName("deve remover item aprovado diretamente")
        void shouldRemoveApprovedItemDirectly() {
            ServiceOrderResponse result = serviceOrderService.removeItem(1L, 10L, user);

            assertThat(result.status()).isEqualTo(ServiceOrderStatus.IN_PROGRESS);
            assertThat(result.approvedAt()).isEqualTo(NOW_LOCAL);
            assertThat(result.totalAmount()).isEqualByComparingTo("80.00");
            assertThat(product.getStockQuantity()).isEqualTo(50);
            verify(stockMovementRepository, times(1)).save(any(StockMovement.class));
        }

        @Test
        @DisplayName("deve aumentar desconto diretamente")
        void shouldIncreaseDiscountDirectly() {
            stubClientAndVehicle(client, vehicle);

            ServiceOrderResponse result = serviceOrderService.update(1L,
                    request(1L, 1L, new BigDecimal("20.00")), adminUser);

            assertThat(result.status()).isEqualTo(ServiceOrderStatus.IN_PROGRESS);
            assertThat(result.approvedAt()).isEqualTo(NOW_LOCAL);
            assertThat(result.totalAmount()).isEqualByComparingTo("150.00");
            assertThat(product.getStockQuantity()).isEqualTo(48);
        }

        @Test
        @DisplayName("deve impedir troca de cliente ou veiculo")
        void shouldForbidClientOrVehicleChange() {
            assertThatThrownBy(() -> serviceOrderService.update(1L, request(2L, 2L, null), adminUser))
                    .isInstanceOf(BusinessException.class);
            assertThat(product.getStockQuantity()).isEqualTo(48);
        }

        @Test
        @DisplayName("não deve voltar ao orçamento ao mudar só observações, quilometragem e responsável")
        void shouldKeepApprovalWhenOnlyNotesMileageAndResponsibleChange() {
            stubClientAndVehicle(client, vehicle);
            when(userRepository.findById(5L)).thenReturn(Optional.of(mechanic(5L, true)));

            ServiceOrderResponse result = serviceOrderService.update(1L,
                    request(1L, 1L, null).toBuilder()
                            .notes("Cliente pediu pressa")
                            .entryMileage(2000)
                            .responsibleId(5L)
                            .build(), adminUser);

            assertThat(result.status()).isEqualTo(ServiceOrderStatus.IN_PROGRESS);
            assertThat(result.approvedAt()).isEqualTo(NOW_LOCAL);
            assertThat(result.approvedTotal()).isEqualByComparingTo("170.00");
            assertThat(product.getStockQuantity()).isEqualTo(48);
            verifyNoInteractions(stockMovementRepository);
        }

        @Test
        @DisplayName("deve tratar o desconto igual com escala diferente como sem alteração")
        void shouldIgnoreDiscountScaleDifference() {
            order.setDiscountAmount(new BigDecimal("10.0"));
            order.setTotalAmount(new BigDecimal("160.00"));
            stubClientAndVehicle(client, vehicle);

            ServiceOrderResponse result = serviceOrderService.update(1L,
                    request(1L, 1L, new BigDecimal("10.00")), adminUser);

            assertThat(result.status()).isEqualTo(ServiceOrderStatus.IN_PROGRESS);
            verifyNoInteractions(stockMovementRepository);
        }

        @Test
        @DisplayName("deve permitir item pendente ao mecanico responsavel")
        void shouldAllowResponsibleMechanicToAddPendingItems() {
            User responsible = mechanic(5L, true);
            order.setResponsible(responsible);

            ServiceOrderResponse result = serviceOrderService.addItem(1L, serviceItem(), responsible);

            assertThat(result.status()).isEqualTo(ServiceOrderStatus.IN_PROGRESS);
            assertThat(product.getStockQuantity()).isEqualTo(48);
        }

        @Test
        @DisplayName("deve recusar peça com produto inativo também depois da aprovação")
        void shouldFailWithInactiveNewProduct() {
            Product inactive = Product.builder().name("Velho").salePrice(BigDecimal.TEN).stockQuantity(3)
                    .active(false).build();
            inactive.setId(3L);
            when(productRepository.findById(3L)).thenReturn(Optional.of(inactive));

            assertThatThrownBy(() -> serviceOrderService.addItem(1L, partItem(3L, 1), user))
                    .isInstanceOf(BusinessException.class)
                    .hasMessage("Produto inativo");
        }
    }

    @Nested
    @DisplayName("OS sem registro de aprovação")
    class LegacyOrder {

        @BeforeEach
        void setUpLegacyOrder() {
            order.setStatus(ServiceOrderStatus.IN_PROGRESS);
            order.getItems().add(item(10L, ServiceOrderItemType.PART, product, 2, "45.00"));
            order.setPartsAmount(new BigDecimal("90.00"));
            order.setTotalAmount(new BigDecimal("90.00"));
            stubOrderForUpdate();
            lenient().when(serviceOrderRepository.save(any(ServiceOrder.class))).thenAnswer(i -> i.getArgument(0));
            lenient().when(productRepository.findByIdWithLock(1L)).thenReturn(Optional.of(product));
            lenient().when(stockMovementRepository.save(any(StockMovement.class))).thenAnswer(i -> i.getArgument(0));
        }

        @Test
        @DisplayName("deve continuar baixando só o estoque do item novo e sem voltar ao orçamento")
        void shouldKeepTakingStockOfNewItemOnly() {
            ServiceOrderResponse result = serviceOrderService.addItem(1L, partItem(1L, 3), user);

            assertThat(result.status()).isEqualTo(ServiceOrderStatus.IN_PROGRESS);
            assertThat(result.approvedAt()).isNull();
            assertStockMovement(MovementType.OUT, 3, order);
        }

        @Test
        @DisplayName("deve continuar estornando só o item removido e sem voltar ao orçamento")
        void shouldKeepRestoringRemovedItemOnly() {
            ServiceOrderResponse result = serviceOrderService.removeItem(1L, 10L, user);

            assertThat(result.status()).isEqualTo(ServiceOrderStatus.IN_PROGRESS);
            assertStockMovement(MovementType.IN, 2, order);
        }

        @Test
        @DisplayName("deve atualizar o desconto sem voltar ao orçamento")
        void shouldUpdateDiscountWithoutReturningToQuote() {
            stubClientAndVehicle(client, vehicle);

            ServiceOrderResponse result = serviceOrderService.update(1L,
                    request(1L, 1L, new BigDecimal("20.00")), adminUser);

            assertThat(result.status()).isEqualTo(ServiceOrderStatus.IN_PROGRESS);
            assertThat(result.totalAmount()).isEqualByComparingTo("70.00");
            verifyNoInteractions(stockMovementRepository);
        }

        @Test
        @DisplayName("deve estornar as peças ao cancelar")
        void shouldRestoreStockOnCancel() {
            serviceOrderService.changeStatus(1L, ServiceOrderStatus.CANCELLED, user);

            assertStockMovement(MovementType.IN, 2, order);
        }
    }

    @Nested
    @DisplayName("cancelamento depois da aprovação")
    class CancelAfterApproval {

        @Test
        @DisplayName("deve estornar as peças ao cancelar uma OS aprovada e manter a aprovação registrada")
        void shouldRestoreStockAndKeepApprovalData() {
            order.getItems().add(item(10L, ServiceOrderItemType.PART, product, 2, "45.00"));
            order.setTotalAmount(new BigDecimal("90.00"));
            order.approve(operatorUser, NOW_LOCAL);
            stubOrderForUpdate();
            stubSave();
            when(productRepository.findByIdWithLock(1L)).thenReturn(Optional.of(product));
            when(stockMovementRepository.save(any(StockMovement.class))).thenAnswer(i -> i.getArgument(0));

            ServiceOrderResponse result = serviceOrderService.changeStatus(1L, ServiceOrderStatus.CANCELLED, user);

            assertThat(result.status()).isEqualTo(ServiceOrderStatus.CANCELLED);
            assertThat(result.approvedAt()).isEqualTo(NOW_LOCAL);
            assertStockMovement(MovementType.IN, 2, order);
        }
    }

    @Nested
    @DisplayName("solicitações de cancelamento")
    class CancellationRequests {

        private User responsible;

        @BeforeEach
        void setUpOrder() {
            responsible = mechanic(5L, true);
            order.setResponsible(responsible);
            order.setStatus(ServiceOrderStatus.IN_PROGRESS);
            stubOrderForUpdate();
        }

        @Test
        @DisplayName("deve registrar a solicitação do mecânico responsável e mostrá-la na OS")
        void shouldRecordRequestOfResponsibleMechanic() {
            when(cancellationRequestRepository.findPendingByServiceOrderId(1L))
                    .thenReturn(Optional.empty())
                    .thenAnswer(i -> Optional.of(savedRequest()));

            ServiceOrderResponse result = serviceOrderService.requestCancellation(1L, "Cliente desistiu", responsible);

            ServiceOrderCancellationRequest saved = savedRequest();
            assertThat(saved.getReason()).isEqualTo("Cliente desistiu");
            assertThat(saved.getRequestedBy()).isSameAs(responsible);
            assertThat(saved.getRequestedAt()).isEqualTo(NOW_LOCAL);
            assertThat(saved.getStatus()).isEqualTo(ServiceOrderCancellationRequestStatus.PENDING);
            assertThat(result.status()).isEqualTo(ServiceOrderStatus.IN_PROGRESS);
            assertThat(result.cancellationRequestPending()).isTrue();
            assertThat(result.cancellationRequestReason()).isEqualTo("Cliente desistiu");
            assertThat(result.cancellationRequestedByUserName()).isEqualTo("Mecânico");
            assertThat(result.cancellationRequestedAt()).isEqualTo(NOW_LOCAL);
        }

        @ParameterizedTest
        @EnumSource(value = Role.class, names = { "ADMIN", "OPERADOR" })
        @DisplayName("deve aceitar a solicitação de admin e operador, mesmo sem responsável")
        void shouldAcceptRequestOfStaff(Role role) {
            order.setResponsible(null);
            User staff = User.builder().name("Equipe").role(role).build();
            staff.setId(9L);

            serviceOrderService.requestCancellation(1L, "Cliente desistiu", staff);

            verify(cancellationRequestRepository).save(any(ServiceOrderCancellationRequest.class));
        }

        @Test
        @DisplayName("não deve aceitar solicitação de outro mecânico nem de OS sem responsável")
        void shouldForbidRequestOfAnotherMechanic() {
            User other = mechanic(6L, true);

            assertThatThrownBy(() -> serviceOrderService.requestCancellation(1L, "Motivo", other))
                    .isInstanceOf(ForbiddenOperationException.class)
                    .hasMessage("Apenas o mecânico responsável pode alterar esta OS");
            order.setResponsible(null);
            assertThatThrownBy(() -> serviceOrderService.requestCancellation(1L, "Motivo", responsible))
                    .isInstanceOf(ForbiddenOperationException.class);

            verify(cancellationRequestRepository, never()).save(any());
        }

        @ParameterizedTest
        @EnumSource(value = ServiceOrderStatus.class, names = { "COMPLETED", "CANCELLED", "REJECTED" })
        @DisplayName("não deve aceitar solicitação de OS que não pode mais ser cancelada")
        void shouldRejectRequestOfNonCancellableOrder(ServiceOrderStatus status) {
            order.setStatus(status);

            assertThatThrownBy(() -> serviceOrderService.requestCancellation(1L, "Motivo", responsible))
                    .isInstanceOf(BusinessException.class)
                    .hasMessage("Só é possível solicitar o cancelamento de uma OS com status "
                            + "ORÇAMENTO, ABERTA, EM ANDAMENTO ou AGUARDANDO PEÇAS");

            verify(cancellationRequestRepository, never()).save(any());
        }

        @ParameterizedTest
        @EnumSource(value = ServiceOrderStatus.class, names = { "QUOTE", "OPEN", "IN_PROGRESS", "WAITING_PARTS" })
        @DisplayName("deve aceitar solicitação nos status que permitem cancelar")
        void shouldAcceptRequestOfCancellableOrder(ServiceOrderStatus status) {
            order.setStatus(status);

            serviceOrderService.requestCancellation(1L, "Motivo", operatorUser);

            verify(cancellationRequestRepository).save(any(ServiceOrderCancellationRequest.class));
        }

        @Test
        @DisplayName("não deve aceitar uma segunda solicitação pendente")
        void shouldRejectSecondPendingRequest() {
            when(cancellationRequestRepository.findPendingByServiceOrderId(1L))
                    .thenReturn(Optional.of(pendingRequest()));

            assertThatThrownBy(() -> serviceOrderService.requestCancellation(1L, "Motivo", responsible))
                    .isInstanceOf(BusinessException.class)
                    .hasMessage("Já existe uma solicitação de cancelamento pendente para esta OS");

            verify(cancellationRequestRepository, never()).save(any());
        }

        @Test
        @DisplayName("deve cancelar a OS aprovada, estornar as peças e fechar a solicitação como aprovada")
        void shouldCancelOrderAndApproveRequest() {
            stubSave();
            order.getItems().add(item(10L, ServiceOrderItemType.PART, product, 2, "45.00"));
            order.approve(operatorUser, NOW_LOCAL);
            order.setStatus(ServiceOrderStatus.IN_PROGRESS);
            ServiceOrderCancellationRequest request = pendingRequest();
            when(cancellationRequestRepository.findPendingByServiceOrderId(1L))
                    .thenReturn(Optional.of(request), Optional.empty());
            when(productRepository.findByIdWithLock(1L)).thenReturn(Optional.of(product));
            when(stockMovementRepository.save(any(StockMovement.class))).thenAnswer(i -> i.getArgument(0));

            ServiceOrderResponse result = serviceOrderService.approveCancellation(1L, adminUser);

            assertThat(result.status()).isEqualTo(ServiceOrderStatus.CANCELLED);
            assertThat(result.cancellationRequestPending()).isFalse();
            assertThat(product.getStockQuantity()).isEqualTo(52);
            assertStockMovement(MovementType.IN, 2, order);
            assertThat(request.getStatus()).isEqualTo(ServiceOrderCancellationRequestStatus.APPROVED);
            assertThat(request.getDecidedBy()).isSameAs(adminUser);
            assertThat(request.getDecidedAt()).isEqualTo(NOW_LOCAL);
        }

        @Test
        @DisplayName("não deve mexer no estoque ao aprovar o cancelamento de um orçamento")
        void shouldNotTouchStockWhenCancellingQuote() {
            stubSave();
            order.setStatus(ServiceOrderStatus.QUOTE);
            order.getItems().add(item(10L, ServiceOrderItemType.PART, product, 2, "45.00"));
            when(cancellationRequestRepository.findPendingByServiceOrderId(1L))
                    .thenReturn(Optional.of(pendingRequest()));

            ServiceOrderResponse result = serviceOrderService.approveCancellation(1L, operatorUser);

            assertThat(result.status()).isEqualTo(ServiceOrderStatus.CANCELLED);
            verifyNoInteractions(stockMovementRepository);
        }

        @Test
        @DisplayName("não deve aprovar nem negar quando não há solicitação pendente")
        void shouldRejectDecisionWithoutPendingRequest() {
            when(cancellationRequestRepository.findPendingByServiceOrderId(1L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> serviceOrderService.approveCancellation(1L, adminUser))
                    .isInstanceOf(BusinessException.class)
                    .hasMessage("Não há solicitação de cancelamento pendente para esta OS");
            assertThatThrownBy(() -> serviceOrderService.denyCancellation(1L, null, adminUser))
                    .isInstanceOf(BusinessException.class)
                    .hasMessage("Não há solicitação de cancelamento pendente para esta OS");

            assertThat(order.getStatus()).isEqualTo(ServiceOrderStatus.IN_PROGRESS);
        }

        @Test
        @DisplayName("deve negar a solicitação sem alterar a OS")
        void shouldDenyRequestAndKeepOrder() {
            ServiceOrderCancellationRequest request = pendingRequest();
            when(cancellationRequestRepository.findPendingByServiceOrderId(1L))
                    .thenReturn(Optional.of(request), Optional.empty());

            ServiceOrderResponse result = serviceOrderService.denyCancellation(1L, "Peça já foi comprada", operatorUser);

            assertThat(result.status()).isEqualTo(ServiceOrderStatus.IN_PROGRESS);
            assertThat(result.cancellationRequestPending()).isFalse();
            assertThat(request.getStatus()).isEqualTo(ServiceOrderCancellationRequestStatus.DENIED);
            assertThat(request.getDecidedBy()).isSameAs(operatorUser);
            assertThat(request.getDecidedAt()).isEqualTo(NOW_LOCAL);
            assertThat(request.getDecisionReason()).isEqualTo("Peça já foi comprada");
            verify(serviceOrderRepository, never()).save(any());
            verifyNoInteractions(stockMovementRepository);
        }

        @ParameterizedTest
        @CsvSource({ "CANCELLED", "COMPLETED" })
        @DisplayName("deve fechar sozinha a solicitação pendente quando a OS é cancelada ou concluída por outro caminho")
        void shouldCloseRequestWhenOrderEndsByAnotherPath(ServiceOrderStatus target) {
            stubSave();
            order.getItems().add(item(10L, ServiceOrderItemType.SERVICE, null, 1, "80.00"));
            ServiceOrderCancellationRequest request = pendingRequest();
            when(cancellationRequestRepository.findPendingByServiceOrderId(1L)).thenReturn(Optional.of(request));

            serviceOrderService.changeStatus(1L, target, adminUser);

            assertThat(request.getStatus()).isEqualTo(ServiceOrderCancellationRequestStatus.DENIED);
            assertThat(request.getDecidedBy()).isNull();
            assertThat(request.getDecidedAt()).isEqualTo(NOW_LOCAL);
            assertThat(request.getDecisionReason()).startsWith("Encerrada automaticamente");
            verify(cancellationRequestRepository).save(request);
        }

        @Test
        @DisplayName("deve fechar sozinha a solicitação pendente quando o orçamento é recusado")
        void shouldCloseRequestWhenQuoteIsRejected() {
            stubSave();
            order.setStatus(ServiceOrderStatus.QUOTE);
            ServiceOrderCancellationRequest request = pendingRequest();
            when(cancellationRequestRepository.findPendingByServiceOrderId(1L)).thenReturn(Optional.of(request));

            serviceOrderService.reject(1L, null, operatorUser);

            assertThat(request.getStatus()).isEqualTo(ServiceOrderCancellationRequestStatus.DENIED);
            assertThat(request.getDecidedBy()).isNull();
        }

        @Test
        @DisplayName("deve manter a solicitação pendente quando a OS continua podendo ser cancelada")
        void shouldKeepRequestWhenOrderStaysCancellable() {
            stubSave();
            ServiceOrderCancellationRequest request = pendingRequest();
            lenient().when(cancellationRequestRepository.findPendingByServiceOrderId(1L))
                    .thenReturn(Optional.of(request));

            serviceOrderService.changeStatus(1L, ServiceOrderStatus.WAITING_PARTS, adminUser);

            assertThat(request.isPending()).isTrue();
        }

        private ServiceOrderCancellationRequest pendingRequest() {
            return ServiceOrderCancellationRequest.builder()
                    .serviceOrder(order)
                    .reason("Cliente desistiu")
                    .requestedBy(responsible)
                    .requestedAt(NOW_LOCAL.minusHours(1))
                    .build();
        }

        private ServiceOrderCancellationRequest savedRequest() {
            ArgumentCaptor<ServiceOrderCancellationRequest> captor = ArgumentCaptor
                    .forClass(ServiceOrderCancellationRequest.class);
            verify(cancellationRequestRepository).save(captor.capture());
            return captor.getValue();
        }
    }

    @Nested
    @DisplayName("findDecisions")
    class FindDecisions {

        @Test
        @DisplayName("deve listar as decisões da OS")
        void shouldListDecisions() {
            when(serviceOrderRepository.existsById(1L)).thenReturn(true);
            ServiceOrderDecision decision = ServiceOrderDecision.builder()
                    .serviceOrder(order)
                    .decision(ServiceOrderDecisionType.APPROVED)
                    .decidedBy(operatorUser)
                    .decidedAt(NOW_LOCAL)
                    .totalAmount(new BigDecimal("90.00"))
                    .build();
            operatorUser.setId(7L);
            when(decisionRepository.findAllByServiceOrderId(1L)).thenReturn(List.of(decision));

            List<ServiceOrderDecisionResponse> result = serviceOrderService.findDecisions(1L);

            assertThat(result).singleElement().satisfies(response -> {
                assertThat(response.decision()).isEqualTo(ServiceOrderDecisionType.APPROVED);
                assertThat(response.decidedByUserId()).isEqualTo(7L);
                assertThat(response.decidedByUserName()).isEqualTo("Operador");
                assertThat(response.totalAmount()).isEqualByComparingTo("90.00");
                assertThat(response.serviceOrderId()).isEqualTo(1L);
            });
        }

        @Test
        @DisplayName("deve lançar exceção quando a OS não existe")
        void shouldThrowWhenOrderNotFound() {
            when(serviceOrderRepository.existsById(99L)).thenReturn(false);

            assertThatThrownBy(() -> serviceOrderService.findDecisions(99L))
                    .isInstanceOf(ResourceNotFoundException.class);
        }
    }

    @Nested
    @DisplayName("custo dos itens")
    class ItemCost {

        @Test
        @DisplayName("deve gravar no item o custo do produto no momento em que é adicionado")
        void shouldSnapshotProductCostWhenItemIsAdded() {
            product.setCostPrice(new BigDecimal("20.00"));
            stubOrderForUpdate();
            stubSave();
            stubProductWithStock();

            ServiceOrderResponse result = serviceOrderService.addItem(1L, partItem(1L, 3), adminUser);

            assertThat(order.getItems().get(0).getUnitCost()).isEqualByComparingTo("20.00");
            assertThat(result.items().get(0).unitCost()).isEqualByComparingTo("20.00");
            assertThat(result.items().get(0).totalCost()).isEqualByComparingTo("60.00");
            assertThat(result.items().get(0).costStatus()).isEqualTo(ItemCostStatus.KNOWN);
        }

        @Test
        @DisplayName("não deve alterar o custo de um item já adicionado quando o custo do produto muda")
        void shouldKeepItemCostWhenProductCostChanges() {
            product.setCostPrice(new BigDecimal("20.00"));
            stubOrderForUpdate();
            stubSave();
            stubProductWithStock();
            serviceOrderService.addItem(1L, partItem(1L, 1), adminUser);

            product.setCostPrice(new BigDecimal("35.00"));
            serviceOrderService.addItem(1L, partItem(1L, 1), adminUser);

            assertThat(order.getItems().get(0).getUnitCost()).isEqualByComparingTo("20.00");
            assertThat(order.getItems().get(1).getUnitCost()).isEqualByComparingTo("35.00");
        }

        @Test
        @DisplayName("deve marcar o custo como desconhecido quando o produto não tem custo")
        void shouldReportUnknownCostWhenProductHasNoCost() {
            product.setCostPrice(null);
            stubOrderForUpdate();
            stubSave();
            stubProductWithStock();

            ServiceOrderResponse result = serviceOrderService.addItem(1L, partItem(1L, 1), adminUser);

            assertThat(result.items().get(0).unitCost()).isNull();
            assertThat(result.items().get(0).totalCost()).isNull();
            assertThat(result.items().get(0).costStatus()).isEqualTo(ItemCostStatus.UNKNOWN);
            assertThat(result.unknownCostItems()).isEqualTo(1);
        }

        @Test
        @DisplayName("deve marcar serviço e peça sem produto como sem custo aplicável")
        void shouldReportNotApplicableCostForServiceAndPartWithoutProduct() {
            stubOrderForUpdate();
            stubSave();
            serviceOrderService.addItem(1L, serviceItem(), adminUser);

            ServiceOrderResponse result = serviceOrderService.addItem(1L, partItem(null, 1), adminUser);

            assertThat(result.items()).extracting(ServiceOrderItemResponse::costStatus)
                    .containsOnly(ItemCostStatus.NOT_APPLICABLE);
            assertThat(result.items()).extracting(ServiceOrderItemResponse::unitCost).containsOnlyNulls();
            assertThat(result.unknownCostItems()).isZero();
        }

        @Test
        @DisplayName("deve calcular custo conhecido e margem descontando o desconto da OS")
        void shouldCalculateKnownCostAndMarginAfterDiscount() {
            order.setDiscountAmount(new BigDecimal("10.00"));
            order.getItems().add(item(1L, ServiceOrderItemType.SERVICE, null, 1, "80.00"));
            order.getItems().add(costedPart(2L, 2, "45.00", "20.00"));
            order.getItems().add(costedPart(3L, 1, "45.00", null));
            stubOrderForUpdate();
            stubClientAndVehicle(client, vehicle);
            stubSave();

            ServiceOrderResponse result = serviceOrderService.update(1L,
                    request(1L, 1L, new BigDecimal("10.00")), adminUser);

            assertThat(result.totalAmount()).isEqualByComparingTo("205.00");
            assertThat(result.costAmount()).isEqualByComparingTo("40.00");
            assertThat(result.marginAmount()).isEqualByComparingTo("165.00");
            assertThat(result.unknownCostItems()).isEqualTo(1);
        }

        @Test
        @DisplayName("não deve expor custo nem margem ao operador")
        void shouldHideCostFromOperator() {
            order.getItems().add(costedPart(2L, 2, "45.00", "20.00"));
            stubOrderForUpdate();
            stubClientAndVehicle(client, vehicle);
            stubSave();

            ServiceOrderResponse result = serviceOrderService.update(1L, request(1L, 1L, null), operatorUser);

            assertThat(result.costAmount()).isNull();
            assertThat(result.marginAmount()).isNull();
            assertThat(result.unknownCostItems()).isNull();
            ServiceOrderItemResponse item = result.items().get(0);
            assertThat(item.unitCost()).isNull();
            assertThat(item.totalCost()).isNull();
            assertThat(item.costStatus()).isNull();
        }

        private ServiceOrderItem costedPart(Long id, int quantity, String unitPrice, String unitCost) {
            ServiceOrderItem part = item(id, ServiceOrderItemType.PART, product, quantity, unitPrice);
            part.setUnitCost(unitCost == null ? null : new BigDecimal(unitCost));
            return part;
        }

        private void stubProductWithStock() {
            when(productRepository.findByIdWithLock(1L)).thenReturn(Optional.of(product));
            when(stockMovementRepository.save(any(StockMovement.class))).thenAnswer(i -> i.getArgument(0));
        }
    }

    @Test
    @DisplayName("deve impedir alteração do preço do catálogo pelo mecânico")
    void shouldRejectCatalogPriceOverride() {
        User mechanic = mechanic(9L, true);
        order.setResponsible(mechanic);
        stubOrderForUpdate();
        var catalog = com.suaoficina.servicecatalog.ServiceCatalogItem.builder()
                .name("Revisão").defaultPrice(new BigDecimal("80.00")).build();
        when(serviceCatalogItemRepository.findByIdForReference(10L)).thenReturn(Optional.of(catalog));
        var request = ServiceOrderItemRequest.builder().type(ServiceOrderItemType.SERVICE)
                .serviceCatalogId(10L).unitPrice(new BigDecimal("79.99")).build();

        assertThatThrownBy(() -> serviceOrderService.addItem(1L, request, mechanic))
                .isInstanceOf(ForbiddenOperationException.class)
                .hasMessage("O preço de serviços do catálogo não pode ser alterado pelo mecânico");
        assertThat(order.getItems()).isEmpty();
    }

    @Test
    @DisplayName("deve permitir preço personalizado do operador e gravar o vínculo do catálogo")
    void shouldAllowOperatorCatalogPriceOverride() {
        stubOrderForUpdate();
        stubSave();
        var catalog = com.suaoficina.servicecatalog.ServiceCatalogItem.builder()
                .name("Revisão").defaultPrice(new BigDecimal("80.00")).build();
        when(serviceCatalogItemRepository.findByIdForReference(10L)).thenReturn(Optional.of(catalog));
        var request = ServiceOrderItemRequest.builder().type(ServiceOrderItemType.SERVICE)
                .serviceCatalogId(10L).unitPrice(new BigDecimal("90.00")).build();

        var result = serviceOrderService.addItem(1L, request, operatorUser);

        assertThat(result.items().get(0).serviceCatalogId()).isEqualTo(10L);
        assertThat(result.items().get(0).description()).isEqualTo("Revisão");
        assertThat(result.items().get(0).unitPrice()).isEqualByComparingTo("90.00");
    }

    private Client client(Long id, boolean active) {
        Client result = Client.builder().name("Cliente " + id).active(active).build();
        result.setId(id);
        return result;
    }

    private Vehicle vehicle(Long id, Client owner, boolean active) {
        Vehicle result = Vehicle.builder()
                .client(owner)
                .licensePlate("ABC1D2" + id)
                .brand("Honda")
                .model("CG 160")
                .active(active)
                .build();
        result.setId(id);
        return result;
    }

    private ServiceOrderItem item(Long id, ServiceOrderItemType type, Product itemProduct, int quantity,
            String unitPrice) {
        ServiceOrderItem result = ServiceOrderItem.builder()
                .serviceOrder(order)
                .type(type)
                .product(itemProduct)
                .description("Item " + id)
                .quantity(quantity)
                .unitPrice(new BigDecimal(unitPrice))
                .totalPrice(new BigDecimal(unitPrice).multiply(BigDecimal.valueOf(quantity)))
                .build();
        result.setId(id);
        return result;
    }

    private User mechanic(Long id, boolean active) {
        User mechanic = User.builder().name("Mecânico").role(Role.MECANICO).active(active).build();
        mechanic.setId(id);
        return mechanic;
    }

    private ServiceOrderRequest request(Long clientId, Long vehicleId, BigDecimal discount,
            ServiceOrderItemRequest... items) {
        return ServiceOrderRequest.builder()
                .clientId(clientId)
                .vehicleId(vehicleId)
                .discountAmount(discount)
                .items(new ArrayList<>(List.of(items)))
                .build();
    }

    private ServiceOrderItemRequest partItem(Long productId, int quantity) {
        return ServiceOrderItemRequest.builder()
                .type(ServiceOrderItemType.PART)
                .productId(productId)
                .description("Óleo Motor 10W40")
                .quantity(quantity)
                .unitPrice(new BigDecimal("45.00"))
                .build();
    }

    private ServiceOrderItemRequest serviceItem() {
        return ServiceOrderItemRequest.builder()
                .type(ServiceOrderItemType.SERVICE)
                .description("Troca de óleo")
                .quantity(1)
                .unitPrice(new BigDecimal("80.00"))
                .build();
    }

    private void stubClientAndVehicle(Client foundClient, Vehicle foundVehicle) {
        when(clientRepository.findById(foundClient.getId())).thenReturn(Optional.of(foundClient));
        when(vehicleRepository.findById(foundVehicle.getId())).thenReturn(Optional.of(foundVehicle));
    }

    private void stubOrderForUpdate() {
        when(serviceOrderRepository.findByIdWithLock(1L)).thenReturn(Optional.of(order));
    }

    private void stubSave() {
        when(serviceOrderRepository.save(any(ServiceOrder.class))).thenAnswer(i -> i.getArgument(0));
    }

    private void assertStockMovement(MovementType type, int quantity, ServiceOrder expectedOrder) {
        ArgumentCaptor<StockMovement> movement = ArgumentCaptor.forClass(StockMovement.class);
        verify(stockMovementRepository).save(movement.capture());
        assertThat(movement.getValue().getType()).isEqualTo(type);
        assertThat(movement.getValue().getQuantity()).isEqualTo(quantity);
        assertThat(movement.getValue().getServiceOrder()).isSameAs(expectedOrder);
    }
}

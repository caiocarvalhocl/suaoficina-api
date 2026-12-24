package com.suaoficina.serviceorder;

import com.suaoficina.category.CategoryRepository;
import com.suaoficina.client.ClientRepository;
import com.suaoficina.exception.BusinessException;
import com.suaoficina.exception.InvalidSortException;
import com.suaoficina.payment.PaymentRepository;
import com.suaoficina.payment.PaymentStatus;
import com.suaoficina.product.ProductRepository;
import com.suaoficina.product.ProductService;
import com.suaoficina.product.StockMovementRepository;
import com.suaoficina.user.Role;
import com.suaoficina.user.User;
import com.suaoficina.user.UserRepository;
import com.suaoficina.vehicle.VehicleRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ServiceOrderFilterServiceTest {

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
    private User viewer;
    private Pageable pageable;

    @BeforeEach
    void setUp() {
        ProductService productService = new ProductService(productRepository, categoryRepository,
                stockMovementRepository, org.mockito.Mockito.mock(com.suaoficina.supplier.SupplierRepository.class));
        serviceOrderService = new ServiceOrderService(serviceOrderRepository, serviceOrderItemRepository,
                clientRepository, vehicleRepository, productRepository, productService, userRepository,
                paymentRepository, decisionRepository, cancellationRequestRepository,
                Clock.fixed(Instant.parse("2026-03-10T12:00:00Z"), ZoneOffset.UTC), new com.suaoficina.audit.AuditLogger(org.mockito.Mockito.mock(com.suaoficina.audit.AuditEventWriter.class), java.time.Clock.systemUTC()), org.mockito.Mockito.mock(QuoteLinkRevocation.class), org.mockito.Mockito.mock(OrderNotificationService.class), serviceCatalogItemRepository);
        viewer = User.builder().name("Admin").role(Role.ADMIN).build();
        pageable = PageRequest.of(0, 20);
    }

    private ServiceOrderFilter filter(LocalDate createdFrom, LocalDate createdTo, LocalDate completedFrom,
            LocalDate completedTo) {
        return new ServiceOrderFilter(null, null, null, null, null, null, null, null, createdFrom, createdTo,
                completedFrom, completedTo, null, null);
    }

    private void stubEmptySearch() {
        when(serviceOrderRepository.search(anyString(), anyString(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));
    }

    @Test
    @DisplayName("deve passar todos os filtros ao repositório")
    void shouldPassEveryFilterToTheRepository() {
        stubEmptySearch();
        ServiceOrderFilter filter = new ServiceOrderFilter(" Maria ", ServiceOrderStatus.COMPLETED,
                PaymentStatus.PAID, 7L, true, 3L, 4L, 5L, LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 31),
                LocalDate.of(2026, 4, 1), LocalDate.of(2026, 4, 30),
                LocalDate.of(2026, 5, 1), LocalDate.of(2026, 5, 31));

        serviceOrderService.findAll(filter, pageable, viewer);

        verify(serviceOrderRepository).search("Maria", "Maria", ServiceOrderStatus.COMPLETED, "PAID", 7L, true, 3L,
                4L, 5L, LocalDateTime.of(2026, 3, 1, 0, 0), LocalDateTime.of(2026, 4, 1, 0, 0),
                LocalDateTime.of(2026, 4, 1, 0, 0), LocalDateTime.of(2026, 5, 1, 0, 0),
                LocalDateTime.of(2026, 5, 1, 0, 0), LocalDateTime.of(2026, 6, 1, 0, 0), pageable);
    }

    @Test
    @DisplayName("deve deixar os filtros opcionais nulos quando não são informados")
    void shouldLeaveOptionalFiltersNull() {
        stubEmptySearch();

        serviceOrderService.findAll(filter(null, null, null, null), pageable, viewer);

        verify(serviceOrderRepository).search("", "", null, null, null, null, null, null, null, null, null, null,
                null, null, null, pageable);
    }

    @Test
    @DisplayName("deve incluir o último dia do período de abertura")
    void shouldIncludeLastDayOfCreatedPeriod() {
        stubEmptySearch();
        ArgumentCaptor<LocalDateTime> before = ArgumentCaptor.forClass(LocalDateTime.class);

        serviceOrderService.findAll(filter(LocalDate.of(2026, 12, 31), LocalDate.of(2026, 12, 31), null, null),
                pageable, viewer);

        verify(serviceOrderRepository).search(anyString(), anyString(), any(), any(), any(), any(), any(), any(),
                any(), eq(LocalDateTime.of(2026, 12, 31, 0, 0)), before.capture(), any(), any(), any(), any(), any(Pageable.class));
        assertThat(before.getValue()).isEqualTo(LocalDateTime.of(2027, 1, 1, 0, 0));
    }

    @Test
    @DisplayName("deve recusar o período de abertura com a data inicial posterior à final")
    void shouldRejectInvertedCreatedPeriod() {
        assertThatThrownBy(() -> serviceOrderService.findAll(
                filter(LocalDate.of(2026, 3, 2), LocalDate.of(2026, 3, 1), null, null), pageable, viewer))
                .isInstanceOf(BusinessException.class)
                .hasMessage("A data inicial de abertura não pode ser posterior à data final");

        verifyNoInteractions(serviceOrderRepository);
    }

    @Test
    @DisplayName("deve recusar o período de conclusão com a data inicial posterior à final")
    void shouldRejectInvertedCompletedPeriod() {
        assertThatThrownBy(() -> serviceOrderService.findAll(
                filter(null, null, LocalDate.of(2026, 3, 2), LocalDate.of(2026, 3, 1)), pageable, viewer))
                .isInstanceOf(BusinessException.class)
                .hasMessage("A data inicial de conclusão não pode ser posterior à data final");

        verifyNoInteractions(serviceOrderRepository);
    }

    @Test
    @DisplayName("deve ordenar pelos campos permitidos acrescentando o id como desempate")
    void shouldSortByAllowedFieldsWithIdTiebreaker() {
        stubEmptySearch();
        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);

        serviceOrderService.findAll(filter(null, null, null, null),
                PageRequest.of(1, 10, Sort.by(Sort.Direction.DESC, "client.name")), viewer);

        verify(serviceOrderRepository).search(anyString(), anyString(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), captor.capture());
        assertThat(captor.getValue().getPageNumber()).isEqualTo(1);
        assertThat(captor.getValue().getSort().stream().map(Sort.Order::getProperty))
                .containsExactly("client.name", "id");
    }

    @Test
    @DisplayName("deve recusar campo de ordenação fora da lista sem consultar o repositório")
    void shouldRejectUnknownSortField() {
        assertThatThrownBy(() -> serviceOrderService.findAll(filter(null, null, null, null),
                PageRequest.of(0, 20, Sort.by("notes")), viewer))
                .isInstanceOf(InvalidSortException.class);

        verify(serviceOrderRepository, never()).search(anyString(), anyString(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any(), any(), any(), any(Pageable.class));
    }

    @Test
    @DisplayName("deve recusar campo de ordenação fora da lista na consulta por veículo")
    void shouldRejectUnknownSortFieldByVehicle() {
        assertThatThrownBy(() -> serviceOrderService.findByVehicle(1L,
                PageRequest.of(0, 20, Sort.by("notes")), viewer))
                .isInstanceOf(InvalidSortException.class);

        verifyNoInteractions(serviceOrderRepository);
    }
}

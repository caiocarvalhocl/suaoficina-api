package com.suaoficina.serviceorder;

import com.suaoficina.audit.AuditLogger;
import com.suaoficina.client.Client;
import com.suaoficina.client.ClientRepository;
import com.suaoficina.exception.BusinessException;
import com.suaoficina.exception.ForbiddenOperationException;
import com.suaoficina.exception.ResourceNotFoundException;
import com.suaoficina.payment.PaidAmount;
import com.suaoficina.payment.PaymentRepository;
import com.suaoficina.payment.PaymentStatus;
import com.suaoficina.payment.PaymentSummary;
import com.suaoficina.product.MovementType;
import com.suaoficina.product.Product;
import com.suaoficina.product.ProductRepository;
import com.suaoficina.product.ProductService;
import com.suaoficina.product.StockMovementRequest;
import com.suaoficina.shared.DatePeriod;
import com.suaoficina.servicecatalog.ServiceCatalogItem;
import com.suaoficina.servicecatalog.ServiceCatalogItemRepository;
import com.suaoficina.shared.SortableFields;
import com.suaoficina.user.Role;
import com.suaoficina.user.User;
import com.suaoficina.user.UserRepository;
import com.suaoficina.vehicle.Vehicle;
import com.suaoficina.vehicle.VehicleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
public class ServiceOrderService {

    private static final SortableFields SORTABLE_FIELDS = SortableFields.of("id", "createdAt", "completedAt", "expectedDeliveryAt",
            "status", "totalAmount", "client.name", "vehicle.licensePlate", "vehicle.model", "responsible.name");

    private final ServiceOrderRepository serviceOrderRepository;
    private final ServiceOrderItemRepository serviceOrderItemRepository;
    private final ClientRepository clientRepository;
    private final VehicleRepository vehicleRepository;
    private final ProductRepository productRepository;
    private final ProductService productService;
    private final UserRepository userRepository;
    private final PaymentRepository paymentRepository;
    private final ServiceOrderDecisionRepository decisionRepository;
    private final ServiceOrderCancellationRequestRepository cancellationRequestRepository;
    private final Clock clock;
    private final AuditLogger auditLogger;
    private final QuoteLinkRevocation quoteLinkRevocation;
    private final OrderNotificationService notifications;
    private final ServiceCatalogItemRepository serviceCatalogItemRepository;

    @Transactional(readOnly = true)
    public Page<ServiceOrderResponse> findAll(ServiceOrderFilter filter, Pageable pageable, User currentUser) {
        if (filter.paymentStatus() != null && currentUser.getRole() == Role.MECANICO) {
            throw new AccessDeniedException("Acesso negado");
        }
        Pageable sortedPageable = SORTABLE_FIELDS.apply(pageable);
        DatePeriod created = DatePeriod.of(filter.createdFrom(), filter.createdTo(), "abertura");
        DatePeriod completed = DatePeriod.of(filter.completedFrom(), filter.completedTo(), "conclusão");
        DatePeriod expected = DatePeriod.of(filter.expectedFrom(), filter.expectedTo(), "entrega prevista");
        String term = Objects.requireNonNullElse(filter.search(), "").trim();
        PaymentStatus paymentStatus = filter.paymentStatus();

        Page<ServiceOrder> orders = serviceOrderRepository.search(term, term.replace("-", ""), filter.status(),
                paymentStatus != null ? paymentStatus.name() : null, filter.responsibleId(),
                filter.cancellationRequested(), filter.clientId(), filter.vehicleId(), filter.productId(),
                created.start(), created.endExclusive(), completed.start(), completed.endExclusive(),
                expected.start(), expected.endExclusive(),
                sortedPageable);

        return toResponses(orders, currentUser);
    }

    @Transactional(readOnly = true)
    public ServiceOrderResponse findById(Long id, User currentUser) {
        ServiceOrder order = getOrderOrThrow(id);
        return toResponse(order, currentUser);
    }

    @Transactional(readOnly = true)
    public Page<ServiceOrderResponse> findByVehicle(Long vehicleId, Pageable pageable, User currentUser) {
        return toResponses(serviceOrderRepository.findByVehicleId(vehicleId, SORTABLE_FIELDS.apply(pageable)),
                currentUser);
    }

    @Transactional(readOnly = true)
    public Long countByStatus(ServiceOrderStatus status) {
        return serviceOrderRepository.countByStatus(status);
    }

    @Transactional(readOnly = true)
    public List<ServiceOrderDecisionResponse> findDecisions(Long id) {
        if (!serviceOrderRepository.existsById(id)) {
            throw orderNotFound(id);
        }
        return decisionRepository.findAllByServiceOrderId(id).stream()
                .map(ServiceOrderDecisionResponse::fromEntity)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ServiceOrderCancellationRequestResponse> findCancellationRequests(Long id) {
        if (!serviceOrderRepository.existsById(id)) {
            throw orderNotFound(id);
        }
        return cancellationRequestRepository.findAllByServiceOrderId(id).stream()
                .map(ServiceOrderCancellationRequestResponse::fromEntity)
                .toList();
    }

    @Transactional
    public ServiceOrderResponse create(ServiceOrderRequest request, User authenticatedUser) {
        Client client = getClientForCreation(request.clientId());
        Vehicle vehicle = getVehicleForCreation(request.vehicleId());
        assertVehicleBelongsToClient(vehicle, client);
        User responsible = getResponsibleForCreation(request.responsibleId());

        ServiceOrder order = ServiceOrder.builder()
                .client(client)
                .vehicle(vehicle)
                .user(authenticatedUser)
                .responsible(responsible)
                .status(ServiceOrderStatus.QUOTE)
                .entryMileage(request.entryMileage())
                .discountAmount(request.discountAmount() != null ? request.discountAmount() : BigDecimal.ZERO)
                .notes(request.notes())
                .reportedProblem(request.reportedProblem())
                .fuelLevel(request.fuelLevel())
                .accessories(request.accessories())
                .expectedDeliveryAt(request.expectedDeliveryAt())
                .warrantyDays(request.warrantyDays())
                .warrantyTerms(request.warrantyTerms())
                .build();

        if (request.items() != null && !request.items().isEmpty()) {
            order = serviceOrderRepository.save(order);
            for (ServiceOrderItemRequest itemReq : request.items()) {
                addItemToOrder(order, itemReq, authenticatedUser);
            }
        }
        recalculateTotals(order);
        return toResponse(serviceOrderRepository.save(order), authenticatedUser);
    }

    @Transactional
    public ServiceOrderResponse update(Long id, ServiceOrderRequest request, User currentUser) {
        ServiceOrder order = getOrderForUpdate(id);
        assertCanChange(order, currentUser);
        if (currentUser.getRole() == Role.MECANICO) {
            assertMechanicChecklistUpdate(order, request);
            assertEditable(order);
            order.setReportedProblem(request.reportedProblem());
            order.setFuelLevel(request.fuelLevel());
            return toResponse(serviceOrderRepository.save(order), currentUser);
        }

        assertEditable(order);
        assertApprovedTerms(order, request);
        Client client = getClientForUpdate(request.clientId(), order);
        Vehicle vehicle = getVehicleForUpdate(request.vehicleId(), order);

        if (!request.clientId().equals(order.getClient().getId())
                || !request.vehicleId().equals(order.getVehicle().getId())) {
            assertVehicleBelongsToClient(vehicle, client);
        }

        if (changesQuotedTerms(order, request)) {
            quoteLinkRevocation.revoke(order.getId(), currentUser.getId());
        }

        order.setClient(client);
        order.setVehicle(vehicle);
        order.setResponsible(getResponsibleForUpdate(request.responsibleId(), order));
        order.setEntryMileage(request.entryMileage());
        order.setNotes(request.notes());
        order.setReportedProblem(request.reportedProblem());
        order.setFuelLevel(request.fuelLevel());
        order.setAccessories(request.accessories());
        order.setExpectedDeliveryAt(request.expectedDeliveryAt());
        order.setWarrantyDays(request.warrantyDays());
        order.setWarrantyTerms(request.warrantyTerms());
        order.setDiscountAmount(request.discountAmount() != null ? request.discountAmount() : BigDecimal.ZERO);

        recalculateTotals(order);

        return toResponse(serviceOrderRepository.save(order), currentUser);
    }

    @Transactional
    public ServiceOrderResponse addItem(Long osId, ServiceOrderItemRequest itemRequest, User currentUser) {
        ServiceOrder order = getOrderForUpdate(osId);
        assertCanChange(order, currentUser);
        assertEditable(order);

        quoteLinkRevocation.revoke(order.getId(), currentUser.getId());
        ServiceOrderItem item = addItemToOrder(order, itemRequest, currentUser);
        recalculateTotals(order);

        if (item.isPendingApproval()) {
            serviceOrderItemRepository.save(item);
            auditLogger.event("ADDENDUM_ITEM_ADDED", currentUser.getId(), "orderId", osId, "itemId", item.getId());
        }
        return toResponse(serviceOrderRepository.save(order), currentUser);
    }

    @Transactional
    public ServiceOrderResponse removeItem(Long osId, Long itemId, User currentUser) {
        ServiceOrder order = getOrderForUpdate(osId);
        assertCanChange(order, currentUser);
        assertEditable(order);

        ServiceOrderItem item = order.getItems().stream()
                .filter(i -> i.getId().equals(itemId))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Item da ordem de serviço", itemId));

        quoteLinkRevocation.revoke(order.getId(), currentUser.getId());
        if (holdsStock(order) && !item.isPendingApproval()) {
            restoreItemStock(order, item, "Estorno - Item removido da OS #" + osId, currentUser);
        }

        order.getItems().remove(item);
        serviceOrderItemRepository.delete(item);
        serviceOrderItemRepository.flush();
        recalculateTotals(order);
        auditLogger.event("SERVICE_ORDER_ITEM_REMOVED", currentUser.getId(), "orderId", osId, "itemId", itemId);

        return toResponse(serviceOrderRepository.save(order), currentUser);
    }

    @Transactional
    public ServiceOrderResponse changeStatus(Long id, ServiceOrderStatus newStatus, User currentUser) {
        ServiceOrder order = getOrderForUpdate(id);
        assertCanChange(order, currentUser);
        assertMechanicDoesNotCancel(currentUser, newStatus);
        validateStatusTransition(order.getStatus(), newStatus);
        assertCanComplete(order, newStatus);
        quoteLinkRevocation.revoke(id, currentUser.getId());

        if (newStatus == ServiceOrderStatus.COMPLETED) {
            order.setCompletedAt(LocalDateTime.now(clock));
            order.setCommissionPercent(order.getResponsible() == null ? null : order.getResponsible().getCommissionPercent());
            order.setCommissionSnapshotted(true);

            if (order.getEntryMileage() != null) {
                Vehicle vehicle = order.getVehicle();
                if (vehicle.getCurrentMileage() == null || order.getEntryMileage() > vehicle.getCurrentMileage()) {
                    vehicle.setCurrentMileage(order.getEntryMileage());
                    vehicleRepository.save(vehicle);
                }
            }
        }

        if (newStatus == ServiceOrderStatus.CANCELLED) {
            returnStockOfCancelledOrder(order, currentUser);
        }

        order.setStatus(newStatus);
        closePendingCancellationRequest(order, newStatus);
        if (newStatus == ServiceOrderStatus.COMPLETED) {
            notifications.completed(order);
        }
        return toResponse(serviceOrderRepository.save(order), currentUser);
    }

    @Transactional
    public ServiceOrderResponse requestCancellation(Long id, String reason, User currentUser) {
        ServiceOrder order = getOrderForUpdate(id);
        assertCanChange(order, currentUser);
        assertCancellable(order);
        if (cancellationRequestRepository.findPendingByServiceOrderId(id).isPresent()) {
            throw new BusinessException("Já existe uma solicitação de cancelamento pendente para esta OS");
        }

        cancellationRequestRepository.save(ServiceOrderCancellationRequest.builder()
                .serviceOrder(order)
                .reason(reason)
                .requestedBy(currentUser)
                .requestedAt(LocalDateTime.now(clock))
                .build());

        return toResponse(order, currentUser);
    }

    @Transactional
    public ServiceOrderResponse approveCancellation(Long id, User currentUser) {
        ServiceOrder order = getOrderForUpdate(id);
        ServiceOrderCancellationRequest request = getPendingCancellationRequestOrThrow(id);
        validateStatusTransition(order.getStatus(), ServiceOrderStatus.CANCELLED);

        returnStockOfCancelledOrder(order, currentUser);
        order.setStatus(ServiceOrderStatus.CANCELLED);
        quoteLinkRevocation.revoke(id, currentUser.getId());
        request.approve(currentUser, LocalDateTime.now(clock));
        cancellationRequestRepository.save(request);
        auditLogger.event("CANCELLATION_APPROVED", currentUser.getId(), "orderId", id);

        return toResponse(serviceOrderRepository.save(order), currentUser);
    }

    @Transactional
    public ServiceOrderResponse denyCancellation(Long id, String reason, User currentUser) {
        ServiceOrder order = getOrderForUpdate(id);
        ServiceOrderCancellationRequest request = getPendingCancellationRequestOrThrow(id);

        request.deny(currentUser, LocalDateTime.now(clock), reason);
        cancellationRequestRepository.save(request);
        auditLogger.event("CANCELLATION_DENIED", currentUser.getId(), "orderId", id);

        return toResponse(order, currentUser);
    }

    @Transactional
    public ServiceOrderResponse approve(Long id, User currentUser) {
        ServiceOrder order = getOrderForUpdate(id);
        assertDecidable(order, "aprovada");
        quoteLinkRevocation.revoke(id, currentUser.getId());
        approveDecision(order, currentUser);
        return toResponse(serviceOrderRepository.save(order), currentUser);
    }

    void approveDecision(ServiceOrder order, User currentUser) {
        assertDecidable(order, "aprovada");
        boolean addendum = order.canDecideAddendum();
        Long id = order.getId();
        List<ServiceOrderItem> items = addendum
                ? order.getItems().stream().filter(ServiceOrderItem::isPendingApproval).toList()
                : order.getItems();

        lockProductsOfParts(items);
        String reason = "Saída automática - OS #" + id + (addendum ? " aditivo aprovado" : " aprovada");
        for (ServiceOrderItem item : items) {
            takeItemStock(order, item, reason, currentUser);
        }

        LocalDateTime now = LocalDateTime.now(clock);
        if (addendum) {
            items.forEach(item -> item.setPendingApproval(false));
            order.setApprovedTotal(order.getTotalAmount());
            auditLogger.event("ADDENDUM_APPROVED", actorId(currentUser), "orderId", id);
        } else {
            order.approve(currentUser, now);
        }
        saveDecision(order, ServiceOrderDecisionType.APPROVED, currentUser, now, null,
                addendum ? DecisionScope.ADDENDUM : DecisionScope.ORDER);
    }

    @Transactional
    public ServiceOrderResponse reject(Long id, String reason, User currentUser) {
        ServiceOrder order = getOrderForUpdate(id);
        assertDecidable(order, "recusada");
        quoteLinkRevocation.revoke(id, currentUser.getId());
        rejectDecision(order, reason, currentUser);
        return toResponse(serviceOrderRepository.save(order), currentUser);
    }

    void rejectDecision(ServiceOrder order, String reason, User currentUser) {
        assertDecidable(order, "recusada");
        boolean addendum = order.canDecideAddendum();
        saveDecision(order, ServiceOrderDecisionType.REJECTED, currentUser, LocalDateTime.now(clock), reason,
                addendum ? DecisionScope.ADDENDUM : DecisionScope.ORDER);
        if (addendum) {
            order.getItems().removeIf(ServiceOrderItem::isPendingApproval);
            recalculateTotals(order);
            auditLogger.event("ADDENDUM_REJECTED", actorId(currentUser), "orderId", order.getId());
        } else {
            order.setStatus(ServiceOrderStatus.REJECTED);
            closePendingCancellationRequest(order, ServiceOrderStatus.REJECTED);
        }
    }

    private Long actorId(User user) {
        return user == null ? null : user.getId();
    }

    private ServiceOrderResponse toResponse(ServiceOrder order, User viewer) {
        boolean includePayment = viewer.getRole() != Role.MECANICO;
        BigDecimal paid = includePayment && order.acceptsPayments()
                ? paymentRepository.sumActiveAmountByServiceOrderId(order.getId())
                : null;
        ServiceOrderCancellationRequest pending = cancellationRequestRepository
                .findPendingByServiceOrderId(order.getId())
                .orElse(null);
        return ServiceOrderResponse.fromEntity(order, viewer.isAdmin(),
                includePayment ? PaymentSummary.of(order, paid) : null, pending);
    }

    private Page<ServiceOrderResponse> toResponses(Page<ServiceOrder> orders, User viewer) {
        boolean includePayment = viewer.getRole() != Role.MECANICO;
        List<Long> payableIds = orders.stream()
                .filter(order -> includePayment && order.acceptsPayments())
                .map(ServiceOrder::getId)
                .toList();
        Map<Long, BigDecimal> paidByOrder = payableIds.isEmpty() ? Map.of()
                : paymentRepository.sumActiveAmountByServiceOrderIds(payableIds).stream()
                        .collect(Collectors.toMap(PaidAmount::serviceOrderId, PaidAmount::amount));

        Map<Long, ServiceOrderCancellationRequest> pendingByOrder = pendingCancellationRequestsOf(orders);

        return orders.map(order -> ServiceOrderResponse.fromEntity(order, viewer.isAdmin(),
                includePayment ? PaymentSummary.of(order, paidByOrder.get(order.getId())) : null,
                pendingByOrder.get(order.getId())));
    }

    private Map<Long, ServiceOrderCancellationRequest> pendingCancellationRequestsOf(Page<ServiceOrder> orders) {
        List<Long> orderIds = orders.stream().map(ServiceOrder::getId).toList();
        if (orderIds.isEmpty()) return Map.of();

        return cancellationRequestRepository.findPendingByServiceOrderIds(orderIds).stream()
                .collect(Collectors.toMap(request -> request.getServiceOrder().getId(), Function.identity()));
    }

    private Client getClientForCreation(Long clientId) {
        Client client = clientRepository.findById(clientId)
                .orElseThrow(() -> new ResourceNotFoundException("Cliente", clientId));

        if (!client.getActive()) throw new BusinessException("Não é possível abrir uma OS para um cliente inativo");

        return client;
    }

    private Vehicle getVehicleForCreation(Long vehicleId) {
        Vehicle vehicle = vehicleRepository.findById(vehicleId)
                .orElseThrow(() -> new ResourceNotFoundException("Veículo", vehicleId));

        if (!vehicle.getActive()) throw new BusinessException("Não é possível abrir uma OS para um veículo inativo");

        return vehicle;
    }

    private Client getClientForUpdate(Long clientId, ServiceOrder order) {
        Client client = clientRepository.findById(clientId)
                .orElseThrow(() -> new ResourceNotFoundException("Cliente", clientId));

        if (!order.getClient().getId().equals(client.getId()) && !client.getActive()) {
            throw new BusinessException("Cliente inativo");
        }

        return client;
    }

    private Vehicle getVehicleForUpdate(Long vehicleId, ServiceOrder order) {
        Vehicle vehicle = vehicleRepository.findById(vehicleId)
                .orElseThrow(() -> new ResourceNotFoundException("Veículo", vehicleId));

        if (!order.getVehicle().getId().equals(vehicle.getId()) && !vehicle.getActive()) {
            throw new BusinessException("Veículo inativo");
        }

        return vehicle;
    }

    private User getResponsibleForCreation(Long responsibleId) {
        if (responsibleId == null) return null;

        return assertCanBeResponsible(findUserOrThrow(responsibleId));
    }

    private User getResponsibleForUpdate(Long responsibleId, ServiceOrder order) {
        if (responsibleId == null) return null;

        User current = order.getResponsible();
        if (current != null && current.getId().equals(responsibleId)) return current;

        return assertCanBeResponsible(findUserOrThrow(responsibleId));
    }

    private User findUserOrThrow(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Responsável", userId));
    }

    private User assertCanBeResponsible(User user) {
        if (user.getRole() != Role.MECANICO) {
            throw new BusinessException("O responsável deve ser um usuário com perfil de mecânico");
        }
        if (!user.getActive()) {
            throw new BusinessException("Não é possível indicar um mecânico inativo como responsável");
        }
        return user;
    }

    private void assertVehicleBelongsToClient(Vehicle vehicle, Client client) {
        if (!vehicle.getClient().getId().equals(client.getId())) {
            throw new BusinessException("O veículo não pertence ao cliente selecionado");
        }
    }

    private ServiceOrder getOrderOrThrow(Long id) {
        return serviceOrderRepository.findById(id).orElseThrow(() -> orderNotFound(id));
    }

    private ServiceOrder getOrderForUpdate(Long id) {
        return serviceOrderRepository.findByIdWithLock(id).orElseThrow(() -> orderNotFound(id));
    }

    private ResourceNotFoundException orderNotFound(Long id) {
        return new ResourceNotFoundException("Ordem de serviço não encontrada com id: " + id);
    }

    private void assertCanChange(ServiceOrder order, User currentUser) {
        if (currentUser.getRole() != Role.MECANICO) return;

        User responsible = order.getResponsible();
        if (responsible == null || !responsible.getId().equals(currentUser.getId())) {
            throw new ForbiddenOperationException("Apenas o mecânico responsável pode alterar esta OS");
        }
    }

    private void assertMechanicChecklistUpdate(ServiceOrder order, ServiceOrderRequest request) {
        Long responsibleId = order.getResponsible() == null ? null : order.getResponsible().getId();
        if (!Objects.equals(order.getClient().getId(), request.clientId())
                || !Objects.equals(order.getVehicle().getId(), request.vehicleId())
                || !Objects.equals(responsibleId, request.responsibleId())
                || !Objects.equals(order.getEntryMileage(), request.entryMileage())
                || !Objects.equals(order.getNotes(), request.notes())
                || order.getDiscountAmount().compareTo(request.discountAmount()) != 0
                || !Objects.equals(order.getAccessories(), request.accessories())
                || !Objects.equals(order.getExpectedDeliveryAt(), request.expectedDeliveryAt())
                || !Objects.equals(order.getWarrantyDays(), request.warrantyDays())
                || !Objects.equals(order.getWarrantyTerms(), request.warrantyTerms())
                || !request.items().isEmpty()) {
            throw new ForbiddenOperationException("O mecânico só pode editar o defeito relatado e o nível de combustível");
        }
    }

    private void assertMechanicDoesNotCancel(User currentUser, ServiceOrderStatus newStatus) {
        if (currentUser.getRole() == Role.MECANICO && newStatus == ServiceOrderStatus.CANCELLED) {
            throw new ForbiddenOperationException(
                    "O mecânico não pode cancelar a OS diretamente; solicite o cancelamento informando o motivo");
        }
    }

    private void assertCancellable(ServiceOrder order) {
        if (!isCancellable(order.getStatus())) {
            throw new BusinessException("Só é possível solicitar o cancelamento de uma OS com status "
                    + "ORÇAMENTO, ABERTA, EM ANDAMENTO ou AGUARDANDO PEÇAS");
        }
    }

    private boolean isCancellable(ServiceOrderStatus status) {
        return VALID_TRANSITIONS.getOrDefault(status, Set.of()).contains(ServiceOrderStatus.CANCELLED);
    }

    private ServiceOrderCancellationRequest getPendingCancellationRequestOrThrow(Long orderId) {
        return cancellationRequestRepository.findPendingByServiceOrderId(orderId)
                .orElseThrow(() -> new BusinessException("Não há solicitação de cancelamento pendente para esta OS"));
    }

    private void returnStockOfCancelledOrder(ServiceOrder order, User currentUser) {
        if (activePaidAmount(order).signum() > 0) {
            throw new BusinessException("Estorne os pagamentos antes de cancelar a OS.");
        }
        if (holdsStock(order)) {
            restoreStockOfAllItems(order, "Estorno - OS #" + order.getId() + " cancelada", currentUser);
        }
    }

    private void closePendingCancellationRequest(ServiceOrder order, ServiceOrderStatus newStatus) {
        String reason = AUTOMATIC_CLOSING_REASONS.get(newStatus);
        if (reason == null) return;

        cancellationRequestRepository.findPendingByServiceOrderId(order.getId()).ifPresent(request -> {
            request.closeAutomatically(LocalDateTime.now(clock), reason);
            cancellationRequestRepository.save(request);
            auditLogger.event("CANCELLATION_DENIED", auditLogger.actor(), "orderId", order.getId());
        });
    }

    private void assertEditable(ServiceOrder order) {
        if (!EDITABLE_STATUSES.contains(order.getStatus())) {
            throw new BusinessException("Só é possível editar OS com status ORÇAMENTO, ABERTA ou EM ANDAMENTO");
        }
    }

    private void assertDecidable(ServiceOrder order, String action) {
        if (order.getStatus() != ServiceOrderStatus.QUOTE && !order.canDecideAddendum()) {
            throw new BusinessException("Só pode ser " + action + " uma OS com status ORÇAMENTO");
        }
    }

    private void assertCanComplete(ServiceOrder order, ServiceOrderStatus newStatus) {
        if (newStatus == ServiceOrderStatus.COMPLETED && order.hasPendingAddendum()) {
            throw new BusinessException("Há itens aguardando aprovação do cliente. Aprove ou recuse o aditivo antes de concluir.");
        }
        if (newStatus == ServiceOrderStatus.COMPLETED && order.getItems().isEmpty()) {
            throw new BusinessException("Não é possível concluir uma OS sem itens");
        }
    }

    private void lockProducts(Stream<Long> productIds) {
        productIds.filter(Objects::nonNull).distinct().sorted().forEachOrdered(this::getProductForUpdate);
    }

    private void lockProductsOfParts(List<ServiceOrderItem> items) {
        lockProducts(items.stream()
                .filter(item -> item.getType() == ServiceOrderItemType.PART)
                .map(ServiceOrderItem::getProduct)
                .filter(Objects::nonNull)
                .map(Product::getId));
    }

    private boolean holdsStock(ServiceOrder order) {
        return order.getStatus() == ServiceOrderStatus.OPEN
                || order.getStatus() == ServiceOrderStatus.IN_PROGRESS
                || order.getStatus() == ServiceOrderStatus.WAITING_PARTS
                || order.getStatus() == ServiceOrderStatus.COMPLETED;
    }

    private boolean changesQuotedTerms(ServiceOrder order, ServiceOrderRequest request) {
        BigDecimal newDiscount = request.discountAmount() != null ? request.discountAmount() : BigDecimal.ZERO;
        BigDecimal currentDiscount = order.getDiscountAmount() != null ? order.getDiscountAmount() : BigDecimal.ZERO;
        return !request.clientId().equals(order.getClient().getId())
                || !request.vehicleId().equals(order.getVehicle().getId())
                || newDiscount.compareTo(currentDiscount) != 0;
    }

    private void assertApprovedTerms(ServiceOrder order, ServiceOrderRequest request) {
        if (!order.isApproved()) return;

        if (!request.clientId().equals(order.getClient().getId())
                || !request.vehicleId().equals(order.getVehicle().getId())) {
            throw new BusinessException("Não é possível trocar o cliente ou o veículo de uma OS aprovada. Cancele a OS e abra outra.");
        }
        BigDecimal newDiscount = Objects.requireNonNullElse(request.discountAmount(), BigDecimal.ZERO);
        BigDecimal currentDiscount = Objects.requireNonNullElse(order.getDiscountAmount(), BigDecimal.ZERO);
        if (newDiscount.compareTo(currentDiscount) < 0) {
            throw new BusinessException("Não é possível reduzir o desconto de uma OS aprovada. Inclua um aditivo.");
        }
    }

    private void restoreStockOfAllItems(ServiceOrder order, String reason, User currentUser) {
        List<ServiceOrderItem> items = order.getItems().stream()
                .filter(item -> !item.isPendingApproval()).toList();
        lockProductsOfParts(items);
        for (ServiceOrderItem item : items) {
            restoreItemStock(order, item, reason, currentUser);
        }
    }

    private void saveDecision(ServiceOrder order, ServiceOrderDecisionType type, User decidedBy, LocalDateTime when,
            String reason, DecisionScope scope) {
        decisionRepository.save(ServiceOrderDecision.builder()
                .serviceOrder(order)
                .decision(type)
                .scope(scope)
                .decidedBy(decidedBy)
                .channel(decidedBy == null ? DecisionChannel.LINK : DecisionChannel.STAFF)
                .decidedAt(when)
                .totalAmount(order.getTotalAmount())
                .reason(reason)
                .build());
    }

    private Product getProductForUpdate(Long id) {
        return productRepository.findByIdWithLock(id)
                .orElseThrow(() -> new ResourceNotFoundException("Produto", id));
    }

    private ServiceOrderItem addItemToOrder(ServiceOrder order, ServiceOrderItemRequest req, User currentUser) {
        String description = req.description();
        BigDecimal unitPrice = req.unitPrice();
        if (req.serviceCatalogId() != null) {
            if (req.type() != ServiceOrderItemType.SERVICE) {
                throw new BusinessException("Serviço do catálogo só vale para itens de serviço");
            }
            ServiceCatalogItem catalog = serviceCatalogItemRepository.findByIdForReference(req.serviceCatalogId())
                    .orElseThrow(() -> new ResourceNotFoundException("Serviço do catálogo", req.serviceCatalogId()));
            if (!catalog.getActive()) {
                throw new BusinessException("Serviço do catálogo inativo");
            }
            if (currentUser.getRole() == Role.MECANICO && unitPrice != null && unitPrice.compareTo(catalog.getDefaultPrice()) != 0) {
                throw new ForbiddenOperationException("O preço de serviços do catálogo não pode ser alterado pelo mecânico");
            }
            if (description == null || description.isBlank()) {
                description = catalog.getName();
            }
            if (unitPrice == null) {
                unitPrice = catalog.getDefaultPrice();
            }
        }
        if (description == null || description.isBlank()) {
            throw new BusinessException("Descrição é obrigatória");
        }
        if (unitPrice == null) {
            throw new BusinessException("Preço unitário é obrigatório");
        }

        ServiceOrderItem item = ServiceOrderItem.builder()
                .serviceOrder(order)
                .type(req.type())
                .description(description)
                .serviceCatalogId(req.serviceCatalogId())
                .quantity(req.quantity())
                .pendingApproval(order.isApproved() && order.getStatus() != ServiceOrderStatus.QUOTE)
                .build();

        if (req.type() == ServiceOrderItemType.PART && req.productId() != null) {
            boolean takesStock = holdsStock(order) && !item.isPendingApproval();
            Product product = takesStock ? getProductForUpdate(req.productId()) : getProduct(req.productId());

            if (!product.getActive()) throw new BusinessException("Produto inativo");

            item.setProduct(product);
            item.setUnitCost(product.getCostPrice());
            if (currentUser.getRole() == Role.MECANICO) {
                unitPrice = product.getSalePrice();
            }

            if (takesStock) {
                takeItemStock(order, item, "Saída automática - OS #" + order.getId(), currentUser);
            }
        }

        item.setUnitPrice(unitPrice);
        item.setTotalPrice(unitPrice.multiply(BigDecimal.valueOf(req.quantity())));
        order.getItems().add(item);
        return item;
    }

    private Product getProduct(Long id) {
        return productRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Produto", id));
    }

    private void takeItemStock(ServiceOrder order, ServiceOrderItem item, String reason, User currentUser) {
        if (item.getType() == ServiceOrderItemType.PART && item.getProduct() != null) {
            doStockMovement(order, item.getProduct(), item.getQuantity(), MovementType.OUT, reason, currentUser);
        }
    }

    private void restoreItemStock(ServiceOrder order, ServiceOrderItem item, String reason, User currentUser) {
        if (item.getType() == ServiceOrderItemType.PART && item.getProduct() != null) {
            doStockMovement(order, item.getProduct(), item.getQuantity(), MovementType.IN, reason, currentUser);
        }
    }

    private void doStockMovement(ServiceOrder order, Product product, int quantity, MovementType type, String reason,
            User currentUser) {
        StockMovementRequest movementReq = new StockMovementRequest(type, quantity, reason);
        productService.addStockMovement(product.getId(), movementReq, currentUser, order);
    }

    private void recalculateTotals(ServiceOrder order) {
        BigDecimal services = BigDecimal.ZERO;
        BigDecimal parts = BigDecimal.ZERO;

        for (ServiceOrderItem item : order.getItems()) {
            if (item.getType() == ServiceOrderItemType.SERVICE) {
                services = services.add(item.getTotalPrice());
            } else {
                parts = parts.add(item.getTotalPrice());
            }
        }

        order.setServicesAmount(services);
        order.setPartsAmount(parts);

        BigDecimal subtotal = services.add(parts);
        BigDecimal discount = order.getDiscountAmount() != null ? order.getDiscountAmount() : BigDecimal.ZERO;

        BigDecimal paid = order.isApproved() ? activePaidAmount(order) : BigDecimal.ZERO;
        order.setTotalAmount(subtotal.subtract(discount));
        if (paid.signum() > 0 && order.payableTotal().compareTo(paid) < 0) {
            throw new BusinessException("O total da OS não pode ficar abaixo do valor já pago. Estorne um pagamento antes.");
        }

        if (discount.compareTo(subtotal) > 0) {
            throw new BusinessException(
                    "Desconto (R$ " + discount + ") não pode ser maior que o subtotal da OS (R$ " + subtotal + ")");
        }
    }

    private BigDecimal activePaidAmount(ServiceOrder order) {
        return Objects.requireNonNullElse(paymentRepository.sumActiveAmountByServiceOrderId(order.getId()), BigDecimal.ZERO);
    }

    private static final Set<ServiceOrderStatus> EDITABLE_STATUSES = Set.of(
            ServiceOrderStatus.QUOTE,
            ServiceOrderStatus.OPEN,
            ServiceOrderStatus.IN_PROGRESS);

    private static final Map<ServiceOrderStatus, Set<ServiceOrderStatus>> VALID_TRANSITIONS = Map.of(
            ServiceOrderStatus.QUOTE, Set.of(
                    ServiceOrderStatus.CANCELLED),
            ServiceOrderStatus.OPEN, Set.of(
                    ServiceOrderStatus.IN_PROGRESS,
                    ServiceOrderStatus.CANCELLED),
            ServiceOrderStatus.IN_PROGRESS, Set.of(
                    ServiceOrderStatus.WAITING_PARTS,
                    ServiceOrderStatus.COMPLETED,
                    ServiceOrderStatus.CANCELLED),
            ServiceOrderStatus.WAITING_PARTS, Set.of(
                    ServiceOrderStatus.IN_PROGRESS,
                    ServiceOrderStatus.CANCELLED));

    private static final Map<ServiceOrderStatus, String> AUTOMATIC_CLOSING_REASONS = Map.of(
            ServiceOrderStatus.CANCELLED, "Encerrada automaticamente: a OS foi cancelada",
            ServiceOrderStatus.COMPLETED, "Encerrada automaticamente: a OS foi concluída",
            ServiceOrderStatus.REJECTED, "Encerrada automaticamente: o orçamento da OS foi recusado");

    private static final Set<ServiceOrderStatus> DECIDED_BY_DEDICATED_ACTIONS = Set.of(
            ServiceOrderStatus.OPEN,
            ServiceOrderStatus.REJECTED);

    private void validateStatusTransition(ServiceOrderStatus current, ServiceOrderStatus target) {
        if (current == ServiceOrderStatus.COMPLETED) {
            throw new BusinessException("OS já concluída não pode ter o status alterado");
        }
        if (current == ServiceOrderStatus.CANCELLED) {
            throw new BusinessException("OS cancelada não pode ter o status alterado");
        }
        if (current == ServiceOrderStatus.REJECTED) {
            throw new BusinessException("OS recusada não pode ter o status alterado");
        }
        if (current == ServiceOrderStatus.QUOTE && DECIDED_BY_DEDICATED_ACTIONS.contains(target)) {
            throw new BusinessException("Para aprovar ou recusar o orçamento, use as ações de aprovação e recusa");
        }

        Set<ServiceOrderStatus> allowed = VALID_TRANSITIONS.get(current);
        if (allowed == null || !allowed.contains(target)) {
            throw new BusinessException(
                    String.format("Transição inválida: %s → %s", current, target));
        }
    }
}

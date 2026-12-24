package com.suaoficina.shared;

import com.suaoficina.audit.AuditLogger;
import com.suaoficina.auth.PasswordResetTokenRepository;
import com.suaoficina.auth.RefreshTokenRepository;
import com.suaoficina.category.Category;
import com.suaoficina.category.CategoryRepository;
import com.suaoficina.exception.BusinessException;
import com.suaoficina.exception.ConflictException;
import com.suaoficina.exception.ResourceNotFoundException;
import com.suaoficina.payment.PaymentRepository;
import com.suaoficina.payable.PayableRepository;
import com.suaoficina.payment.PaymentReversalRequestRepository;
import com.suaoficina.product.Product;
import com.suaoficina.product.ProductRepository;
import com.suaoficina.product.StockMovementRepository;
import com.suaoficina.serviceorder.ServiceOrderCancellationRequestRepository;
import com.suaoficina.serviceorder.ServiceOrderDecisionRepository;
import com.suaoficina.serviceorder.ServiceOrderItemRepository;
import com.suaoficina.serviceorder.ServiceOrderRepository;
import com.suaoficina.user.Role;
import com.suaoficina.user.User;
import com.suaoficina.user.UserRepository;
import com.suaoficina.vehicle.Vehicle;
import com.suaoficina.vehicle.VehicleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class RecordDeletionService {

    private static final String VEHICLE_CONFLICT = "Não é possível excluir o veículo: ele possui ordens de serviço ou histórico vinculado. Desative-o em vez de excluir.";
    private static final String PRODUCT_CONFLICT = "Não é possível excluir o produto: ele possui uso em ordens de serviço ou movimentações de estoque. Desative-o em vez de excluir.";
    private static final String CATEGORY_CONFLICT = "Não é possível excluir a categoria: ela possui produtos vinculados. Desative-a em vez de excluir.";
    private static final String USER_CONFLICT = "Não é possível excluir o usuário: ele possui histórico no sistema. Desative-o em vez de excluir.";

    private final VehicleRepository vehicleRepository;
    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final UserRepository userRepository;
    private final ServiceOrderRepository serviceOrderRepository;
    private final ServiceOrderItemRepository serviceOrderItemRepository;
    private final StockMovementRepository stockMovementRepository;
    private final PaymentRepository paymentRepository;
    private final PayableRepository payableRepository;
    private final PaymentReversalRequestRepository reversalRequestRepository;
    private final ServiceOrderDecisionRepository serviceOrderDecisionRepository;
    private final com.suaoficina.serviceorder.QuoteLinkRepository quoteLinks;
    private final ServiceOrderCancellationRequestRepository cancellationRequestRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final AuditLogger auditLogger;
    private final com.suaoficina.auth.TotpRecoveryCodeRepository recoveryCodes;

    @Transactional
    public void deleteVehicle(Long id) {
        Vehicle vehicle = vehicleRepository.lockById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Veículo", id));
        if (serviceOrderRepository.existsByVehicleId(id)) {
            throw new ConflictException(VEHICLE_CONFLICT);
        }
        try {
            vehicleRepository.delete(vehicle);
            vehicleRepository.flush();
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException(VEHICLE_CONFLICT);
        }
        auditLogger.event("VEHICLE_DELETED", auditLogger.actor(), "vehicleId", id);
    }

    @Transactional
    public void deleteProduct(Long id) {
        Product product = productRepository.findByIdWithLock(id)
                .orElseThrow(() -> new ResourceNotFoundException("Produto", id));
        if (serviceOrderItemRepository.existsByProductId(id) || stockMovementRepository.existsByProductId(id)) {
            throw new ConflictException(PRODUCT_CONFLICT);
        }
        try {
            productRepository.delete(product);
            productRepository.flush();
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException(PRODUCT_CONFLICT);
        }
        auditLogger.event("PRODUCT_DELETED", auditLogger.actor(), "productId", id);
    }

    @Transactional
    public void deleteCategory(Long id) {
        Category category = categoryRepository.lockById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Categoria não encontrada com id: " + id));
        if (productRepository.existsByCategoryId(id)) {
            throw new ConflictException(CATEGORY_CONFLICT);
        }
        try {
            categoryRepository.delete(category);
            categoryRepository.flush();
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException(CATEGORY_CONFLICT);
        }
        auditLogger.event("CATEGORY_DELETED", auditLogger.actor(), "categoryId", id);
    }

    @Transactional
    public void deleteUser(Long id, Long currentUserId) {
        userRepository.lockActiveByRole(Role.ADMIN);
        User user = userRepository.lockById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado"));
        if (id.equals(currentUserId)) {
            throw new BusinessException("Você não pode excluir o próprio usuário.");
        }
        if (user.getRole() == Role.ADMIN && user.getActive()
                && userRepository.countByRoleAndActiveTrue(Role.ADMIN) <= 1) {
            throw new ConflictException("Não é possível excluir o último administrador ativo.");
        }
        if (hasUserHistory(id)) {
            throw new ConflictException(USER_CONFLICT);
        }
        try {
            refreshTokenRepository.deleteAllByUserId(id);
            passwordResetTokenRepository.deleteAllByUserId(id);
            recoveryCodes.deleteAllByUserId(id);
            userRepository.delete(user);
            userRepository.flush();
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException(USER_CONFLICT);
        }
        auditLogger.event("USER_DELETED", currentUserId, "userId", id);
    }

    private boolean hasUserHistory(Long id) {
        return serviceOrderRepository.existsByUserId(id)
                || serviceOrderRepository.existsByResponsibleId(id)
                || serviceOrderRepository.existsByApprovedById(id)
                || paymentRepository.existsByUserId(id)
                || paymentRepository.existsByReversedById(id)
                || payableRepository.existsByUserId(id)
                || stockMovementRepository.existsByUserId(id)
                || quoteLinks.existsByCreatedById(id)
                || serviceOrderDecisionRepository.existsByDecidedById(id)
                || cancellationRequestRepository.existsByRequestedById(id)
                || cancellationRequestRepository.existsByDecidedById(id)
                || reversalRequestRepository.existsByRequestedById(id)
                || reversalRequestRepository.existsByDecidedById(id);
    }
}

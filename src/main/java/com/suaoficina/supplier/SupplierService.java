package com.suaoficina.supplier;

import com.suaoficina.exception.BusinessException;
import com.suaoficina.exception.ResourceNotFoundException;
import com.suaoficina.shared.SortableFields;
import com.suaoficina.shared.DocumentValidator;
import com.suaoficina.audit.AuditLogger;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class SupplierService {
    private static final SortableFields SORTABLE_FIELDS = SortableFields.of("id", "name", "document", "phone", "email", "active", "createdAt", "updatedAt");

    private final SupplierRepository repository;
    private final AuditLogger auditLogger;

    @Transactional(readOnly = true)
    public Page<SupplierResponse> findAll(String search, Boolean active, Pageable pageable) {
        return repository.search(Objects.requireNonNullElse(search, "").trim(), active, SORTABLE_FIELDS.apply(pageable))
                .map(SupplierResponse::fromEntity);
    }

    @Transactional(readOnly = true)
    public SupplierResponse findById(Long id) {
        Supplier entity = getById(id);
        return SupplierResponse.fromEntity(entity);
    }

    @Transactional
    public SupplierResponse create(SupplierRequest request) {
        Supplier entity = new Supplier();
        applyRequest(entity, request);
        return save(entity, "SUPPLIER_CREATED");
    }

    @Transactional
    public SupplierResponse update(Long id, SupplierRequest request) {
        Supplier entity = getByIdForUpdate(id);
        applyRequest(entity, request);
        return save(entity, "SUPPLIER_UPDATED");
    }

    @Transactional
    public SupplierResponse toggleStatus(Long id) {
        Supplier entity = getByIdForUpdate(id);
        if (!entity.getActive()) {
            validateName(entity.getNameKey(), id);
        }
        entity.setActive(!entity.getActive());
        return save(entity, entity.getActive() ? "SUPPLIER_ACTIVATED" : "SUPPLIER_DEACTIVATED");
    }

    private Supplier getById(Long id) {
        return repository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Fornecedor", id));
    }

    private Supplier getByIdForUpdate(Long id) {
        return repository.findByIdWithLock(id).orElseThrow(() -> new ResourceNotFoundException("Fornecedor", id));
    }

    private void applyRequest(Supplier entity, SupplierRequest request) {
        if (entity.getActive()) {
            validateName(Supplier.normalizedName(request.name()), entity.getId());
        }
        DocumentValidator.validate(request.document());
        if (request.document() != null && (entity.getId() == null
                ? repository.existsByDocument(request.document())
                : repository.existsByDocumentAndIdNot(request.document(), entity.getId()))) {
            throw new BusinessException("CPF ou CNPJ já cadastrado em outro fornecedor");
        }
        entity.setName(request.name());
        entity.normalizeName();
        entity.setDocument(request.document());
        entity.setPhone(request.phone());
        entity.setEmail(request.email());
        entity.setNotes(request.notes());
    }

    private void validateName(String nameKey, Long id) {
        if (id == null ? repository.existsByNameKeyAndActiveTrue(nameKey)
                : repository.existsByNameKeyAndActiveTrueAndIdNot(nameKey, id)) {
            throw new BusinessException("Já existe um fornecedor ativo com este nome");
        }
    }

    private SupplierResponse save(Supplier entity, String event) {
        try {
            Supplier saved = repository.saveAndFlush(entity);
            auditLogger.event(event, auditLogger.actor(), "supplierId", saved.getId());
            return SupplierResponse.fromEntity(saved);
        } catch (org.springframework.dao.DataIntegrityViolationException ex) {
            throw new BusinessException("Nome ou documento já cadastrado em outro fornecedor");
        }
    }

    @Transactional(readOnly = true)
    public long countActive() {
        return repository.countByActiveTrue();
    }
}

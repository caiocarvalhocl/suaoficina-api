package com.suaoficina.servicecatalog;

import com.suaoficina.exception.BusinessException;
import com.suaoficina.exception.ResourceNotFoundException;
import com.suaoficina.shared.SortableFields;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class ServiceCatalogItemService {
    private static final SortableFields SORTABLE_FIELDS = SortableFields.of("id", "name", "defaultPrice", "active", "createdAt", "updatedAt");

    private final ServiceCatalogItemRepository repository;

    @Transactional(readOnly = true)
    public Page<ServiceCatalogItemResponse> findAll(String search, Boolean active, Pageable pageable, boolean mechanic) {
        Pageable sortedPageable = SORTABLE_FIELDS.apply(pageable);
        if (mechanic && Boolean.FALSE.equals(active)) {
            return Page.empty(sortedPageable);
        }
        return repository.search(Objects.requireNonNullElse(search, "").trim(), mechanic ? Boolean.TRUE : active, sortedPageable)
                .map(ServiceCatalogItemResponse::fromEntity);
    }

    @Transactional(readOnly = true)
    public ServiceCatalogItemResponse findById(Long id, boolean mechanic) {
        ServiceCatalogItem entity = getById(id);
        if (mechanic && !entity.getActive()) {
            throw new ResourceNotFoundException("Serviço do catálogo não encontrado com id: " + id);
        }
        return ServiceCatalogItemResponse.fromEntity(entity);
    }

    @Transactional
    public ServiceCatalogItemResponse create(ServiceCatalogItemRequest request) {
        ServiceCatalogItem entity = new ServiceCatalogItem();
        applyRequest(entity, request);
        return save(entity);
    }

    @Transactional
    public ServiceCatalogItemResponse update(Long id, ServiceCatalogItemRequest request) {
        ServiceCatalogItem entity = getByIdForUpdate(id);
        applyRequest(entity, request);
        return save(entity);
    }

    @Transactional
    public ServiceCatalogItemResponse toggleStatus(Long id) {
        ServiceCatalogItem entity = getByIdForUpdate(id);
        if (!entity.getActive()) {
            validateName(entity.getNameKey(), id);
        }
        entity.setActive(!entity.getActive());
        return save(entity);
    }

    private ServiceCatalogItem getById(Long id) {
        return repository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Serviço do catálogo", id));
    }

    private ServiceCatalogItem getByIdForUpdate(Long id) {
        return repository.findByIdWithLock(id).orElseThrow(() -> new ResourceNotFoundException("Serviço do catálogo", id));
    }

    private void applyRequest(ServiceCatalogItem entity, ServiceCatalogItemRequest request) {
        if (entity.getActive()) {
            validateName(ServiceCatalogItem.normalizedName(request.name()), entity.getId());
        }
        entity.setName(request.name());
        entity.normalizeName();
        entity.setDescription(request.description());
        entity.setDefaultPrice(request.defaultPrice());
    }

    private void validateName(String nameKey, Long id) {
        if (id == null ? repository.existsByNameKeyAndActiveTrue(nameKey)
                : repository.existsByNameKeyAndActiveTrueAndIdNot(nameKey, id)) {
            throw new BusinessException("Já existe um serviço do catálogo ativo com este nome");
        }
    }

    private ServiceCatalogItemResponse save(ServiceCatalogItem entity) {
        try {
            ServiceCatalogItem saved = repository.saveAndFlush(entity);
            return ServiceCatalogItemResponse.fromEntity(saved);
        } catch (org.springframework.dao.DataIntegrityViolationException ex) {
            throw new BusinessException("Já existe um serviço do catálogo ativo com este nome");
        }
    }
}

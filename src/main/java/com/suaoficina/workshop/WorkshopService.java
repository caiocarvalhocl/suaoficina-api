package com.suaoficina.workshop;

import com.suaoficina.audit.AuditLogger;
import com.suaoficina.shared.DocumentValidator;
import com.suaoficina.fiscal.MunicipalityCatalog;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

@Service
@RequiredArgsConstructor
public class WorkshopService {

    private final MunicipalityCatalog municipalityCatalog;
    private final WorkshopSettingsRepository repository;
    private final AuditLogger auditLogger;

    @Transactional(readOnly = true)
    public WorkshopResponse find() {
        return repository.findById(WorkshopSettings.ID)
                .map(WorkshopResponse::fromEntity)
                .orElseGet(() -> WorkshopResponse.fromEntity(WorkshopSettings.builder().build()));
    }

    public WorkshopResponse update(WorkshopRequest request) {
        if (request.cityCode() != null) {
            municipalityCatalog.validate(request.cityCode(), request.state());
        }
        String currentDocument = repository.findById(WorkshopSettings.ID)
                .map(WorkshopSettings::getDocument)
                .orElse(null);
        if (!Objects.equals(request.document(), currentDocument)) {
            DocumentValidator.validate(request.document());
        }
        WorkshopSettings settings = WorkshopSettings.builder()
                .id(WorkshopSettings.ID)
                .name(request.name())
                .document(request.document())
                .phone(request.phone())
                .email(request.email())
                .address(request.address())
                .city(request.city())
                .state(request.state())
                .legalName(request.legalName())
                .stateRegistration(request.stateRegistration())
                .municipalRegistration(request.municipalRegistration())
                .taxRegime(request.taxRegime())
                .mei(request.mei())
                .cnae(request.cnae())
                .serviceCode(request.serviceCode())
                .issRate(request.issRate())
                .street(request.street())
                .number(request.number())
                .complement(request.complement())
                .district(request.district())
                .cityCode(request.cityCode())
                .zipCode(request.zipCode())
                .defaultCfop(request.defaultCfop())
                .build();

        WorkshopSettings saved;
        try {
            saved = repository.saveAndFlush(settings);
        } catch (DataIntegrityViolationException ex) {
            if (!repository.existsById(WorkshopSettings.ID)) {
                throw ex;
            }
            saved = repository.saveAndFlush(settings);
        }
        auditLogger.event("WORKSHOP_UPDATED", auditLogger.actor());
        return WorkshopResponse.fromEntity(saved);
    }
}

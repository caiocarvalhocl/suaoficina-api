package com.suaoficina.client;

import com.suaoficina.exception.BusinessException;
import com.suaoficina.exception.ResourceNotFoundException;
import com.suaoficina.shared.DatePeriod;
import com.suaoficina.shared.DocumentValidator;
import com.suaoficina.shared.SortableFields;
import com.suaoficina.fiscal.MunicipalityCatalog;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class ClientService {
    private static final SortableFields SORTABLE_FIELDS = SortableFields.of("id", "name", "documentNumber", "phone",
            "email", "city", "state", "active", "createdAt");

    private final MunicipalityCatalog municipalityCatalog;
    private final ClientRepository clientRepository;

    @Transactional(readOnly = true)
    public Page<ClientResponse> findAll(ClientFilter filter, Pageable pageable) {
        Pageable sortedPageable = SORTABLE_FIELDS.apply(pageable);
        DatePeriod created = DatePeriod.of(filter.createdFrom(), filter.createdTo(), "cadastro");
        String term = Objects.requireNonNullElse(filter.search(), "").trim();
        Page<Client> clients = clientRepository.search(term, filter.active(), created.start(),
                created.endExclusive(), sortedPageable);

        return clients.map(ClientResponse::fromEntity);
    }

    @Transactional(readOnly = true)
    public ClientResponse findById(Long id) {
        return ClientResponse.fromEntity(clientRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Cliente", id)));
    }

    private BusinessException duplicateDocument(String document) {
        String type = DocumentValidator.normalizeCharacters(document).length() == 11 ? "CPF" : "CNPJ";
        return new BusinessException(type + " já cadastrado em outro cliente");
    }

    @Transactional
    public ClientResponse create(ClientRequest request) {
        if (request.cityCode() != null) {
            municipalityCatalog.validate(request.cityCode(), request.state());
        }
        DocumentValidator.validate(request.documentNumber());
        if (request.documentNumber() != null && !request.documentNumber().isBlank()
                && clientRepository.existsByDocumentNumber(request.documentNumber())) {
            throw duplicateDocument(request.documentNumber());
        }
        Client client = Client.builder()
                .name(request.name()).documentNumber(request.documentNumber())
                .phone(request.phone()).email(request.email())
                .emailNotifications(request.emailNotifications() == null || request.emailNotifications())
                .address(request.address()).city(request.city())
                .state(request.state()).zipCode(request.zipCode())
                .notes(request.notes())
                .stateRegistration(request.stateRegistration())
                .icmsTaxpayerIndicator(request.icmsTaxpayerIndicator())
                .street(request.street())
                .number(request.number())
                .complement(request.complement())
                .district(request.district())
                .cityCode(request.cityCode())
                .build();
        return ClientResponse.fromEntity(clientRepository.save(client));
    }

    @Transactional
    public ClientResponse update(Long id, ClientRequest request) {
        if (request.cityCode() != null) {
            municipalityCatalog.validate(request.cityCode(), request.state());
        }
        Client client = clientRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Cliente", id));
        if (!Objects.equals(request.documentNumber(), ClientRequest.normalizeDocument(client.getDocumentNumber()))) {
            DocumentValidator.validate(request.documentNumber());
            if (request.documentNumber() != null && clientRepository.existsByDocumentNumber(request.documentNumber())) {
                throw duplicateDocument(request.documentNumber());
            }
            client.setDocumentNumber(request.documentNumber());
        } else if (request.documentNumber() == null) {
            client.setDocumentNumber(null);
        }
        client.setName(request.name());
        client.setPhone(request.phone());
        client.setEmail(request.email());
        if (request.emailNotifications() != null) {
            client.setEmailNotifications(request.emailNotifications());
        }
        client.setAddress(request.address());
        client.setCity(request.city());
        client.setState(request.state());
        client.setZipCode(request.zipCode());
        client.setNotes(request.notes());
        client.setStateRegistration(request.stateRegistration());
        client.setIcmsTaxpayerIndicator(request.icmsTaxpayerIndicator());
        client.setStreet(request.street());
        client.setNumber(request.number());
        client.setComplement(request.complement());
        client.setDistrict(request.district());
        client.setCityCode(request.cityCode());
        return ClientResponse.fromEntity(clientRepository.save(client));
    }

    @Transactional
    public ClientResponse toggleStatus(Long id) {
        Client client = clientRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Cliente", id));
        client.setActive(!client.getActive());
        return ClientResponse.fromEntity(clientRepository.save(client));
    }

    @Transactional(readOnly = true)
    public long countActiveClients() {
        return clientRepository.countActiveClients();
    }
}

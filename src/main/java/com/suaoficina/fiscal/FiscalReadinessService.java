package com.suaoficina.fiscal;

import com.suaoficina.client.Client;
import com.suaoficina.client.ClientRepository;
import com.suaoficina.product.Product;
import com.suaoficina.product.ProductRepository;
import com.suaoficina.shared.DocumentValidator;
import com.suaoficina.workshop.WorkshopSettings;
import com.suaoficina.workshop.WorkshopSettingsRepository;
import lombok.RequiredArgsConstructor;
import jakarta.persistence.EntityManager;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

@Service
@RequiredArgsConstructor
public class FiscalReadinessService {

    private final WorkshopSettingsRepository workshopRepository;
    private final ProductRepository productRepository;
    private final ClientRepository clientRepository;
    private final MunicipalityCatalog municipalities;
    private final EntityManager entityManager;

    @Transactional(readOnly = true)
    public FiscalReadinessResponse find() {
        WorkshopSettings workshop = workshopRepository.findById(WorkshopSettings.ID)
                .orElseGet(() -> WorkshopSettings.builder().build());
        List<String> workshopFields = workshopFields(workshop);
        return new FiscalReadinessResponse(
                new FiscalReadinessResponse.Workshop(workshopFields.isEmpty(), workshopFields),
                summarize(productRepository::findByActiveTrueOrderByIdAsc,
                        product -> new FiscalReadinessResponse.MissingRecord(product.getId(), product.getName(),
                                productFields(product, workshop.getDefaultCfop()))),
                summarize(clientRepository::findByActiveTrueOrderByIdAsc,
                        client -> new FiscalReadinessResponse.MissingRecord(client.getId(), client.getName(),
                                clientFields(client))));
    }

    private <T> FiscalReadinessResponse.Records summarize(Function<Pageable, Slice<T>> query,
            Function<T, FiscalReadinessResponse.MissingRecord> evaluate) {
        long total = 0;
        long ready = 0;
        List<FiscalReadinessResponse.MissingRecord> missing = new ArrayList<>();
        Pageable pageable = PageRequest.of(0, 500);
        Slice<T> records;
        do {
            records = query.apply(pageable);
            for (T entity : records) {
                total++;
                var record = evaluate.apply(entity);
                if (record.fields().isEmpty()) {
                    ready++;
                } else if (missing.size() < 50) {
                    missing.add(record);
                }
                entityManager.detach(entity);
            }
            pageable = records.nextPageable();
        } while (records.hasNext());
        return new FiscalReadinessResponse.Records(total, ready, missing);
    }

    List<String> workshopFields(WorkshopSettings workshop) {
        return workshopFields(workshop, true, true);
    }

    List<String> workshopFields(WorkshopSettings workshop, boolean goods, boolean services) {
        List<String> fields = new ArrayList<>();
        if (!validDocument(workshop.getDocument()) || DocumentValidator.normalizeCharacters(workshop.getDocument()).length() != 14) {
            fields.add("CNPJ");
        }
        addMissing(fields, workshop.getLegalName(), "Razão social");
        if (goods) {
            addMissing(fields, workshop.getStateRegistration(), "Inscrição estadual");
        }
        addMissing(fields, workshop.getTaxRegime(), "Regime tributário");
        addressFields(fields, workshop.getStreet(), workshop.getNumber(), workshop.getDistrict(), workshop.getCity(),
                workshop.getState(), workshop.getCityCode(), workshop.getZipCode());
        if (services) {
            addMissing(fields, workshop.getServiceCode(), "Código de serviço");
            addMissing(fields, workshop.getIssRate(), "Alíquota ISS");
        }
        return fields;
    }

    List<String> productFields(Product product, String defaultCfop) {
        List<String> fields = new ArrayList<>();
        addMissing(fields, product.getNcm(), "NCM");
        addMissing(fields, product.getOrigin(), "Origem");
        if (FiscalText.trim(defaultCfop) == null) {
            addMissing(fields, product.getCfop(), "CFOP");
        }
        addMissing(fields, product.getIcmsCode(), "Código ICMS");
        addMissing(fields, product.getPisCst(), "CST PIS");
        addMissing(fields, product.getCofinsCst(), "CST COFINS");
        if (FiscalText.trim(product.getCommercialUnit()) == null && FiscalText.trim(product.getUnit()) == null) {
            fields.add("Unidade comercial");
        }
        return fields;
    }

    List<String> clientFields(Client client) {
        return clientFields(client, true);
    }

    List<String> clientFields(Client client, boolean goods) {
        List<String> fields = new ArrayList<>();
        addMissing(fields, client.getName(), "Nome");
        if (!validDocument(client.getDocumentNumber())) {
            fields.add("CPF ou CNPJ");
        }
        addressFields(fields, client.getStreet(), client.getNumber(), client.getDistrict(), client.getCity(),
                client.getState(), client.getCityCode(), client.getZipCode());
        if (goods) {
            addMissing(fields, client.getIcmsTaxpayerIndicator(), "Indicador de contribuinte ICMS");
        }
        return fields;
    }

    private void addressFields(List<String> fields, String street, String number, String district, String city,
            String state, String cityCode, String zipCode) {
        addMissing(fields, street, "Logradouro");
        addMissing(fields, number, "Número");
        addMissing(fields, district, "Bairro");
        addMissing(fields, city, "Cidade");
        if (state == null || !state.matches(StateCode.REGEXP)) {
            fields.add("UF");
        }
        if (!municipalities.exists(cityCode) || !municipalities.stateOf(cityCode).equals(state)) {
            fields.add("Código IBGE");
        }
        String normalizedZipCode = FiscalText.zipCode(zipCode);
        if (normalizedZipCode == null || !normalizedZipCode.matches(ZipCode.REGEXP)) {
            fields.add("CEP");
        }
    }

    private boolean validDocument(String document) {
        return FiscalText.trim(document) != null && DocumentValidator.isValid(document);
    }

    private void addMissing(List<String> fields, Object value, String label) {
        if (value == null || value instanceof String text && text.isBlank()) {
            fields.add(label);
        }
    }
}

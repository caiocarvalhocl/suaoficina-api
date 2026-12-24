package com.suaoficina.fiscal;

import com.suaoficina.exception.BusinessException;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class MunicipalityCatalog {

    private final Map<String, Municipality> municipalities;

    public MunicipalityCatalog() {
        Map<String, Municipality> entries = new HashMap<>();
        try (var reader = new BufferedReader(new InputStreamReader(
                new ClassPathResource("fiscal/ibge-municipios.csv").getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String[] parts = line.split(";", -1);
                Municipality municipality = new Municipality(parts[0], parts[1], parts[2]);
                entries.put(municipality.code(), municipality);
            }
        } catch (IOException ex) {
            throw new IllegalStateException("Não foi possível carregar o catálogo de municípios", ex);
        }
        municipalities = Map.copyOf(entries);
    }

    public boolean exists(String cityCode) {
        return cityCode != null && municipalities.containsKey(cityCode);
    }

    public String nameOf(String cityCode) {
        return exists(cityCode) ? municipalities.get(cityCode).name() : null;
    }

    public String stateOf(String cityCode) {
        return exists(cityCode) ? municipalities.get(cityCode).state() : null;
    }

    public void validate(String cityCode, String state) {
        if (!exists(cityCode)) {
            throw new BusinessException("Município não encontrado no catálogo IBGE");
        }
        if (state != null && !stateOf(cityCode).equals(state)) {
            throw new BusinessException("Município não pertence à UF informada");
        }
    }

    public List<Municipality> search(String state, String term, int limit) {
        if (state == null || !state.matches(StateCode.REGEXP)) {
            throw new BusinessException("UF inválida");
        }
        if (limit < 1 || limit > 50) {
            throw new BusinessException("Limite deve estar entre 1 e 50");
        }
        String normalizedTerm = normalize(term == null ? "" : term.strip());
        return municipalities.values().stream()
                .filter(municipality -> municipality.state().equals(state))
                .filter(municipality -> normalize(municipality.name()).contains(normalizedTerm))
                .sorted(Comparator.comparing((Municipality municipality) -> normalize(municipality.name()))
                        .thenComparing(Municipality::code))
                .limit(limit)
                .toList();
    }

    private static String normalize(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    public record Municipality(String code, String name, String state) {
    }
}

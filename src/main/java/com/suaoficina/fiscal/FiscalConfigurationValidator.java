package com.suaoficina.fiscal;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class FiscalConfigurationValidator {
    public FiscalConfigurationValidator(@Value("${app.fiscal.mode:simulation}") String mode,
            @Value("${app.fiscal.series:1}") int series) {
        if (!"simulation".equals(mode)) {
            throw new IllegalStateException("Modo fiscal não suportado nesta versão");
        }
        if (series < 1 || series > 999) {
            throw new IllegalStateException("Série fiscal deve estar entre 1 e 999");
        }
    }
}

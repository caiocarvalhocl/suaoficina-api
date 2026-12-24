package com.suaoficina.fiscal;

import com.suaoficina.shared.DocumentValidator;
import com.suaoficina.workshop.WorkshopSettings;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public final class NfeAccessKey {
    private NfeAccessKey() {
    }

    static String create(WorkshopSettings workshop, FiscalDocument document) {
        String base = String.format(Locale.ROOT, "%s%s%s55%03d%09d1%08d",
                workshop.getCityCode().substring(0, 2),
                document.getIssuedAt().format(DateTimeFormatter.ofPattern("yyMM")),
                DocumentValidator.normalizeCharacters(workshop.getDocument()), document.getSeries(),
                document.getNumber(), Math.floorMod(document.sourceId(), 100000000L));
        return base + digit(base);
    }

    public static int digit(String base) {
        return DocumentValidator.modulo11Digit(base);
    }
}

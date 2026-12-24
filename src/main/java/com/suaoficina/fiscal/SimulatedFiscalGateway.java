package com.suaoficina.fiscal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Locale;

@Component
@RequiredArgsConstructor
public class SimulatedFiscalGateway implements FiscalGateway {
    private final Clock clock;

    @Override
    public String authorize(FiscalDocument document) {
        return String.format(Locale.ROOT, "999%012d", Math.floorMod(
                clock.instant().toEpochMilli() + document.getNumber() * 1000 + document.getSeries() * 2L
                        + document.getType().ordinal(), 1000000000000L));
    }

    @Override
    public String cancel(FiscalDocument document, String reason) {
        return FiscalXml.build(xml -> {
            xml.start("evento");
            xml.attribute("versao", "1.0");
            xml.tag("ambiente", "SIMULACAO");
            xml.tag("tpEvento", "110111");
            xml.tag("documento", document.getAccessKey() == null ? document.getId() : document.getAccessKey());
            xml.tag("nProt", document.getProtocol());
            xml.tag("dhEvento", LocalDateTime.now(clock));
            xml.tag("xJust", reason);
            xml.tag("aviso", "Evento simulado, sem valor fiscal");
            xml.end();
        });
    }
}

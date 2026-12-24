package com.suaoficina.fiscal;

import javax.xml.stream.*;
import java.io.StringWriter;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.function.Consumer;

final class FiscalXml {
    private final XMLStreamWriter writer;

    private FiscalXml(XMLStreamWriter writer) {
        this.writer = writer;
    }

    static String build(Consumer<FiscalXml> content) {
        try {
            StringWriter output = new StringWriter();
            XMLStreamWriter writer = XMLOutputFactory.newFactory().createXMLStreamWriter(output);
            content.accept(new FiscalXml(writer));
            writer.close();
            return output.toString();
        } catch (XMLStreamException ex) {
            throw new IllegalStateException("Falha ao gerar XML fiscal", ex);
        }
    }

    void start(String name) {
        write(() -> writer.writeStartElement(name));
    }

    void namespace(String uri) {
        write(() -> writer.writeDefaultNamespace(uri));
    }

    void attribute(String name, String value) {
        write(() -> writer.writeAttribute(name, value));
    }

    void end() {
        write(writer::writeEndElement);
    }

    void tag(String name, Object value) {
        tag(name, value, 5000);
    }

    void tag(String name, Object value, int limit) {
        if (value == null || value.toString().isBlank()) {
            return;
        }
        start(name);
        StringBuilder text = new StringBuilder();
        value.toString().codePoints().filter(cp -> !Character.isISOControl(cp)
                && (cp >= 32 && cp <= 0xD7FF || cp >= 0xE000 && cp <= 0xFFFD || cp >= 0x10000 && cp <= 0x10FFFF))
                .limit(limit).forEach(text::appendCodePoint);
        write(() -> writer.writeCharacters(text.toString()));
        end();
    }

    static String money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private void write(XmlAction action) {
        try {
            action.run();
        } catch (XMLStreamException ex) {
            throw new IllegalStateException("Falha ao gerar XML fiscal", ex);
        }
    }

    @FunctionalInterface
    private interface XmlAction {
        void run() throws XMLStreamException;
    }
}

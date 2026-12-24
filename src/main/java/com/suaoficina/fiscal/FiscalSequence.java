package com.suaoficina.fiscal;

import jakarta.persistence.*;
import lombok.*;
import java.io.Serializable;

@Entity
@Table(name = "fiscal_sequences")
@IdClass(FiscalSequence.Key.class)
@Getter
@NoArgsConstructor
public class FiscalSequence {
    @Id
    @Enumerated(EnumType.STRING)
    @Column(length = 4)
    private FiscalDocumentType type;
    @Id
    private int series;
    @Column(nullable = false)
    private long lastNumber;

    public FiscalSequence(FiscalDocumentType type, int series) {
        this.type = type;
        this.series = series;
    }

    public long next() {
        if (lastNumber >= 999999999L) {
            throw new com.suaoficina.exception.BusinessException("Numeração fiscal esgotada para esta série");
        }
        return ++lastNumber;
    }

    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode
    public static class Key implements Serializable {
        private FiscalDocumentType type;
        private int series;
    }
}

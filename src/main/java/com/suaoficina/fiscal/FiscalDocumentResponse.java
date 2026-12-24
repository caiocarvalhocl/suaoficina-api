package com.suaoficina.fiscal;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record FiscalDocumentResponse(Long id, Long orderId, Long orderNumber, Long saleId, FiscalDocumentType type,
        FiscalDocumentStatus status, String environment, int series, long number, String accessKey,
        String protocol, LocalDateTime issuedAt, BigDecimal total, String clientName, LocalDateTime cancelledAt,
        String cancelReason, Long createdByUserId, LocalDateTime createdAt) {

    static FiscalDocumentResponse from(FiscalDocument document) {
        return new FiscalDocumentResponse(document.getId(), document.orderId(), document.orderId(), document.saleId(), document.getType(),
                document.getStatus(), document.getEnvironment(), document.getSeries(), document.getNumber(),
                document.getAccessKey(), document.getProtocol(), document.getIssuedAt(), document.getTotal(),
                document.client().getName(), document.getCancelledAt(), document.getCancelReason(),
                document.getCreatedByUserId(), document.getCreatedAt());
    }

    public record Summary(Long id, FiscalDocumentType type, FiscalDocumentStatus status, String environment,
            int series, long number, String accessKey, String protocol, LocalDateTime issuedAt, BigDecimal total) {
        static Summary from(FiscalDocumentResponse document) {
            return new Summary(document.id(), document.type(), document.status(), document.environment(),
                    document.series(), document.number(), document.accessKey(), document.protocol(),
                    document.issuedAt(), document.total());
        }
    }

    public record Row(Long id, Long orderId, Long orderNumber, Long saleId, FiscalDocumentType type, FiscalDocumentStatus status,
            int series, long number, String accessKey, LocalDateTime issuedAt, BigDecimal total, String clientName) {
        static Row from(FiscalDocument document) {
            return new Row(document.getId(), document.orderId(), document.orderId(), document.saleId(), document.getType(), document.getStatus(),
                    document.getSeries(), document.getNumber(), document.getAccessKey(), document.getIssuedAt(),
                    document.getTotal(), document.client().getName());
        }
    }
}

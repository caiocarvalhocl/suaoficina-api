package com.suaoficina.fiscal;

import com.suaoficina.serviceorder.ServiceOrder;
import com.suaoficina.sale.Sale;
import com.suaoficina.client.Client;
import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "fiscal_documents", uniqueConstraints = @UniqueConstraint(columnNames = {"type", "series", "number"}))
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FiscalDocument {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "service_order_id")
    private ServiceOrder serviceOrder;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sale_id")
    private Sale sale;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 4)
    private FiscalDocumentType type;
    @Column(nullable = false, length = 10)
    @Builder.Default
    private String environment = "SIMULACAO";
    @Column(nullable = false)
    private int series;
    @Column(nullable = false)
    private long number;
    @Column(length = 44)
    private String accessKey;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    @Builder.Default
    private FiscalDocumentStatus status = FiscalDocumentStatus.AUTHORIZED_SIMULATED;
    @Column(nullable = false, length = 20)
    private String protocol;
    @Column(nullable = false, columnDefinition = "TEXT", updatable = false)
    private String xml;
    @Column(columnDefinition = "TEXT")
    private String cancellationXml;
    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal total;
    @Column(nullable = false)
    private LocalDateTime issuedAt;
    private LocalDateTime cancelledAt;
    @Column(length = 255)
    private String cancelReason;
    @Column(nullable = false)
    private Long createdByUserId;
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    Long orderId() {
        return serviceOrder == null ? null : serviceOrder.getId();
    }

    Long saleId() {
        return sale == null ? null : sale.getId();
    }

    Long sourceId() {
        return sale == null ? orderId() : saleId();
    }

    Client client() {
        return sale == null ? serviceOrder.getClient() : sale.getClient();
    }

    void authorize(String protocol, String xml) {
        this.protocol = protocol;
        this.xml = xml;
    }

    void assignAccessKey(String accessKey) {
        this.accessKey = accessKey;
    }

    void cancel(String reason, LocalDateTime when, String eventXml) {
        status = FiscalDocumentStatus.CANCELLED_SIMULATED;
        cancelledAt = when;
        cancelReason = reason;
        cancellationXml = eventXml;
    }
}

package com.suaoficina.fiscal;

import com.suaoficina.audit.AuditLogger;
import com.suaoficina.exception.*;
import com.suaoficina.payment.PaymentRepository;
import com.suaoficina.serviceorder.*;
import com.suaoficina.sale.*;
import com.suaoficina.client.Client;
import com.suaoficina.shared.DatePeriod;
import com.suaoficina.shared.SortableFields;
import com.suaoficina.workshop.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;

@Service
public class FiscalDocumentService {
    private static final SortableFields SORTABLE = SortableFields.of("id", "type", "status", "series", "number", "issuedAt", "total", "accessKey");
    private final FiscalDocumentRepository documents;
    private final FiscalSequenceRepository sequences;
    private final ServiceOrderRepository orders;
    private final SaleRepository sales;
    private final WorkshopSettingsRepository workshops;
    private final PaymentRepository payments;
    private final FiscalReadinessService readiness;
    private final FiscalGateway gateway;
    private final NfeXmlBuilder nfe;
    private final NfseXmlBuilder nfse;
    private final AuditLogger audit;
    private final Clock clock;
    private final int series;

    public FiscalDocumentService(FiscalDocumentRepository documents, FiscalSequenceRepository sequences,
            ServiceOrderRepository orders, SaleRepository sales, WorkshopSettingsRepository workshops, PaymentRepository payments,
            FiscalReadinessService readiness, FiscalGateway gateway, NfeXmlBuilder nfe, NfseXmlBuilder nfse,
            AuditLogger audit, Clock clock, @Value("${app.fiscal.series:1}") int series) {
        this.documents = documents;
        this.sequences = sequences;
        this.orders = orders;
        this.sales = sales;
        this.workshops = workshops;
        this.payments = payments;
        this.readiness = readiness;
        this.gateway = gateway;
        this.nfe = nfe;
        this.nfse = nfse;
        this.audit = audit;
        this.clock = clock;
        this.series = series;
    }

    @Transactional
    public FiscalDocumentResponse issue(Long orderId, FiscalDocumentType type, Long actor) {
        ServiceOrder order = orders.findByIdWithLock(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Ordem de serviço", orderId));
        if (order.getStatus() != ServiceOrderStatus.COMPLETED) {
            throw new BusinessException("Só é possível emitir nota de ordens concluídas");
        }
        if (documents.existsByServiceOrderIdAndTypeAndStatus(orderId, type, FiscalDocumentStatus.AUTHORIZED_SIMULATED)) {
            throw new ConflictException("Já existe uma nota autorizada para esta OS. Cancele-a antes de emitir outra");
        }
        WorkshopSettings workshop = workshops.lockSingleton().orElseGet(() -> WorkshopSettings.builder().build());
        ServiceOrderItemType itemType = type == FiscalDocumentType.NFE ? ServiceOrderItemType.PART : ServiceOrderItemType.SERVICE;
        FiscalAmounts amounts = FiscalAmounts.of(order, itemType);
        if (amounts.lines().isEmpty()) {
            throw new BusinessException(type == FiscalDocumentType.NFE ? "A OS não tem itens de peça" : "A OS não tem itens de serviço");
        }
        validate(order.getClient(), workshop, type, amounts);
        long number = nextNumber(type);
        LocalDateTime now = LocalDateTime.now(clock).withNano(0);
        FiscalDocument document = FiscalDocument.builder().serviceOrder(order).type(type).series(series)
                .number(number).total(amounts.total()).issuedAt(now).createdAt(now).createdByUserId(actor).build();
        if (type == FiscalDocumentType.NFE) {
            document.assignAccessKey(NfeAccessKey.create(workshop, document));
        }
        String protocol = gateway.authorize(document);
        String xml = type == FiscalDocumentType.NFE
                ? nfe.build(document, workshop, amounts, payments.findAllByServiceOrderId(orderId))
                : nfse.build(document, workshop, amounts, protocol);
        document.authorize(protocol, xml);
        documents.save(document);
        audit.event("FISCAL_DOCUMENT_SIMULATED", actor, "documentId", document.getId(), "orderId", orderId);
        return FiscalDocumentResponse.from(document);
    }

    @Transactional
    public FiscalDocumentResponse issueSale(Long saleId, Long actor) {
        Sale sale = sales.findByIdWithLock(saleId)
                .orElseThrow(() -> new ResourceNotFoundException("Venda não encontrada com id: " + saleId));
        if (sale.getStatus() != SaleStatus.COMPLETED) {
            throw new BusinessException("Só é possível emitir nota de vendas concluídas");
        }
        if (sale.getClient() == null) {
            throw new BusinessException("Informe um cliente com CPF ou CNPJ na venda para emitir a nota");
        }
        FiscalDocumentType type = FiscalDocumentType.NFE;
        if (documents.existsBySaleIdAndTypeAndStatus(saleId, type, FiscalDocumentStatus.AUTHORIZED_SIMULATED)) {
            throw new ConflictException("Já existe uma nota autorizada para esta venda. Cancele-a antes de emitir outra");
        }
        WorkshopSettings workshop = workshops.lockSingleton().orElseGet(() -> WorkshopSettings.builder().build());
        FiscalAmounts amounts = FiscalAmounts.of(sale);
        validate(sale.getClient(), workshop, type, amounts);
        if (amounts.total().precision() > 12) {
            throw new BusinessException("Valor da venda excede o limite permitido para emissão fiscal");
        }
        long number = nextNumber(type);
        LocalDateTime now = LocalDateTime.now(clock).withNano(0);
        FiscalDocument document = FiscalDocument.builder().sale(sale).type(type).series(series)
                .number(number).total(amounts.total()).issuedAt(now).createdAt(now).createdByUserId(actor).build();
        document.assignAccessKey(NfeAccessKey.create(workshop, document));
        document.authorize(gateway.authorize(document), nfe.buildSale(document, workshop, amounts, sale.getPayments()));
        documents.save(document);
        audit.event("FISCAL_DOCUMENT_SIMULATED", actor, "documentId", document.getId(), "saleId", saleId);
        return FiscalDocumentResponse.from(document);
    }

    private long nextNumber(FiscalDocumentType type) {
        FiscalSequence sequence = sequences.lock(type, series).orElseGet(() -> new FiscalSequence(type, series));
        long number = sequence.next();
        sequences.save(sequence);
        return number;
    }

    private void validate(Client client, WorkshopSettings workshop, FiscalDocumentType type, FiscalAmounts amounts) {
        List<String> missing = new ArrayList<>();
        boolean goods = type == FiscalDocumentType.NFE;
        List<String> workshopFields = readiness.workshopFields(workshop, goods, !goods);
        if (type == FiscalDocumentType.NFSE && FiscalText.trim(workshop.getMunicipalRegistration()) == null) {
            workshopFields.add("Inscrição municipal");
        }
        add(missing, "Oficina", workshopFields);
        add(missing, "Cliente", readiness.clientFields(client, goods));
        if (type == FiscalDocumentType.NFE) {
            for (FiscalAmounts.Line line : amounts.lines()) {
                var item = line.item();
                if (item.product() == null) {
                    throw new BusinessException("A OS tem peça sem produto cadastrado: " + item.description());
                }
                List<String> fields = readiness.productFields(item.product(), workshop.getDefaultCfop());
                add(missing, "Produto " + item.product().getName(), fields);
            }
        }
        if (!missing.isEmpty()) {
            throw new BusinessException("Dados fiscais incompletos: " + String.join("; ", missing));
        }
    }

    private void add(List<String> missing, String name, List<String> fields) {
        if (!fields.isEmpty()) {
            String entry = name + ": " + String.join(", ", fields);
            if (!missing.contains(entry)) {
                missing.add(entry);
            }
        }
    }

    @Transactional(readOnly = true)
    public List<FiscalDocumentResponse> byOrder(Long id) {
        if (!orders.existsById(id)) {
            throw new ResourceNotFoundException("Ordem de serviço", id);
        }
        return documents.findAllByServiceOrderIdOrderByIssuedAtDescIdDesc(id).stream()
                .map(FiscalDocumentResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public Page<FiscalDocumentResponse.Row> list(FiscalDocumentType type, FiscalDocumentStatus status, LocalDate from,
            LocalDate to, Long orderId, Long saleId, Pageable pageable) {
        DatePeriod period = DatePeriod.of(from, to, "emissão");
        return documents.search(type, status, orderId, saleId, period.start(), period.endExclusive(), SORTABLE.apply(pageable))
                .map(FiscalDocumentResponse.Row::from);
    }

    @Transactional(readOnly = true)
    public FiscalDocumentResponse find(Long id) {
        return FiscalDocumentResponse.from(get(id));
    }

    @Transactional(readOnly = true)
    public Download download(Long id, String wrap) {
        FiscalDocument document = get(id);
        if (!Set.of("none", "batch").contains(wrap) || ("batch".equals(wrap) && document.getType() != FiscalDocumentType.NFE)) {
            throw new BusinessException("Formato XML não suportado para este documento");
        }
        String xml = document.getXml();
        if ("batch".equals(wrap)) {
            xml = "<enviNFe versao=\"4.00\" xmlns=\"" + NfeXmlBuilder.NAMESPACE
                    + "\"><idLote>000000000000001</idLote><indSinc>1</indSinc>" + xml + "</enviNFe>";
        }
        String filename = document.getType() == FiscalDocumentType.NFE ? "NFe" + document.getAccessKey() + ".xml"
                : "NFSe-simulada-" + document.getNumber() + ".xml";
        audit.event("FISCAL_XML_DOWNLOADED", audit.actor(), "documentId", id, "orderId", document.orderId(), "saleId", document.saleId());
        return new Download(filename, xml);
    }

    @Transactional
    public FiscalDocumentResponse cancel(Long id, String reason, Long actor) {
        if (reason == null || reason.strip().length() < 15 || reason.strip().length() > 255) {
            throw new BusinessException("Motivo deve ter entre 15 e 255 caracteres");
        }
        FiscalDocument document = documents.lock(id).orElseThrow(() -> new ResourceNotFoundException("Nota", id));
        if (document.getStatus() == FiscalDocumentStatus.CANCELLED_SIMULATED) {
            throw new ConflictException("Nota já cancelada");
        }
        String trimmed = reason.strip();
        document.cancel(trimmed, LocalDateTime.now(clock), gateway.cancel(document, trimmed));
        audit.event("FISCAL_DOCUMENT_CANCELLED_SIMULATED", actor, "documentId", id, "orderId", document.orderId(), "saleId", document.saleId());
        return FiscalDocumentResponse.from(document);
    }

    private FiscalDocument get(Long id) {
        return documents.findById(id).orElseThrow(() -> new ResourceNotFoundException("Nota", id));
    }

    record Download(String filename, String xml) {
    }
}

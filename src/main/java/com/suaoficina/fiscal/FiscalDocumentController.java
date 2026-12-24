package com.suaoficina.fiscal;

import com.suaoficina.user.User;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.*;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class FiscalDocumentController {
    private final FiscalDocumentService service;

    @PostMapping("/service-orders/{id}/fiscal-documents")
    public ResponseEntity<FiscalDocumentResponse.Summary> issue(@PathVariable Long id, @Valid @RequestBody IssueRequest request,
            @AuthenticationPrincipal User user) {
        return ResponseEntity.status(HttpStatus.CREATED).body(FiscalDocumentResponse.Summary.from(service.issue(id, request.type(), user.getId())));
    }

    @PostMapping("/sales/{id}/fiscal-documents")
    public ResponseEntity<FiscalDocumentResponse> issueSale(@PathVariable Long id, @AuthenticationPrincipal User user) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.issueSale(id, user.getId()));
    }

    @GetMapping("/service-orders/{id}/fiscal-documents")
    public List<FiscalDocumentResponse> byOrder(@PathVariable Long id) {
        return service.byOrder(id);
    }

    @GetMapping({"/fiscal-documents", "/fiscal/documents"})
    public Page<FiscalDocumentResponse.Row> list(@RequestParam(required = false) FiscalDocumentType type,
            @RequestParam(required = false) FiscalDocumentStatus status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long orderId, @RequestParam(required = false) Long saleId,
            @PageableDefault(size = 20, sort = "issuedAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return service.list(type, status, from, to, orderId, saleId, pageable);
    }

    @GetMapping({"/fiscal-documents/{id}", "/fiscal/documents/{id}"})
    public FiscalDocumentResponse find(@PathVariable Long id) {
        return service.find(id);
    }

    @GetMapping({"/fiscal-documents/{id}/xml", "/fiscal/documents/{id}/xml"})
    public ResponseEntity<byte[]> xml(@PathVariable Long id, @RequestParam(defaultValue = "none") String wrap) {
        var download = service.download(id, wrap);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_XML).cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(download.filename()).build().toString())
                .body(download.xml().getBytes(StandardCharsets.UTF_8));
    }

    @PostMapping({"/fiscal-documents/{id}/cancel", "/fiscal/documents/{id}/cancel"})
    public FiscalDocumentResponse cancel(@PathVariable Long id, @Valid @RequestBody CancelRequest request,
            @AuthenticationPrincipal User user) {
        return service.cancel(id, request.reason(), user.getId());
    }

    public record IssueRequest(@NotNull FiscalDocumentType type) {
    }

    public record CancelRequest(@NotNull @Size(min = 15, max = 255) String reason) {
        public CancelRequest {
            reason = reason == null ? null : reason.strip();
        }
    }
}

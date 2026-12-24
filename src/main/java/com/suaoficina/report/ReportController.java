package com.suaoficina.report;

import com.suaoficina.user.User;
import com.suaoficina.user.Role;
import com.suaoficina.auth.AdminOrOperator;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequiredArgsConstructor
@RequestMapping("/reports")
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Reports", description = "Management and mechanic productivity reports")
public class ReportController {

    private final RevenueReportService revenueReportService;
    private final MechanicReportService mechanicReportService;
    private final FinancialReportService financialReportService;

    @GetMapping("/receipts")
    @PreAuthorize("hasRole('ADMIN')")
    public ReceiptsResponse receipts(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return financialReportService.receipts(startDate, endDate);
    }

    @GetMapping("/delinquency")
    @PreAuthorize("hasRole('ADMIN')")
    public DelinquencyResponse delinquency(@RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int minDaysOverdue,
            @PageableDefault(size = 20, sort = "balance", direction = Sort.Direction.DESC) Pageable pageable) {
        return financialReportService.delinquency(search, minDaysOverdue, pageable);
    }

    @GetMapping("/daily-cash")
    @AdminOrOperator
    public DailyCashResponse dailyCash(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @AuthenticationPrincipal User viewer) {
        return financialReportService.dailyCash(date, viewer.getRole() == Role.ADMIN);
    }

    @GetMapping("/revenue")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Revenue of completed service orders and counter sales",
            description = "Both dates are inclusive, in yyyy-MM-dd, and use the configured time zone (Brasilia by default)")
    public ResponseEntity<RevenueReportResponse> revenue(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return ResponseEntity.ok(revenueReportService.revenue(startDate, endDate));
    }

    @GetMapping("/mechanics")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERADOR', 'MECANICO')")
    @Operation(summary = "Mechanic productivity by completion date",
            description = "Both dates are inclusive, in yyyy-MM-dd, and revenue is visible only to administrators")
    public ResponseEntity<MechanicReportResponse> mechanics(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @AuthenticationPrincipal User viewer) {
        return ResponseEntity.ok(mechanicReportService.mechanics(from, to, viewer));
    }
}

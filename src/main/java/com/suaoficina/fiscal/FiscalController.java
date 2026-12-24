package com.suaoficina.fiscal;

import com.suaoficina.auth.AdminOrOperator;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/fiscal")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
public class FiscalController {

    private final MunicipalityCatalog municipalityCatalog;
    private final FiscalReadinessService readinessService;

    @GetMapping("/municipalities")
    @AdminOrOperator
    public List<MunicipalityCatalog.Municipality> municipalities(
            @RequestParam String state,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "20") int limit) {
        return municipalityCatalog.search(state, search, limit);
    }

    @GetMapping("/readiness")
    @PreAuthorize("hasRole('ADMIN')")
    public FiscalReadinessResponse readiness() {
        return readinessService.find();
    }
}

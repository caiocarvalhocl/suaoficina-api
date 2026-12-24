package com.suaoficina.client;

import com.suaoficina.auth.AdminOrOperator;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

@RestController
@RequestMapping("/clients")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Clients", description = "Client management")
public class ClientController {
    private final ClientService clientService;

    @GetMapping
    @AdminOrOperator
    @Operation(summary = "List clients",
            description = "createdFrom and createdTo (yyyy-MM-dd, inclusive) filter by registration date; "
                    + "sort accepts id, name, documentNumber, phone, email, city, state, active and createdAt")
    public ResponseEntity<Page<ClientResponse>> findAll(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Boolean active,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate createdFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate createdTo,
            @PageableDefault(size = 20, sort = "name", direction = Sort.Direction.ASC) Pageable pageable) {
        return ResponseEntity.ok(clientService.findAll(new ClientFilter(search, active, createdFrom, createdTo),
                pageable));
    }

    @GetMapping("/{id}")
    @AdminOrOperator
    @Operation(summary = "Find client by ID")
    public ResponseEntity<ClientResponse> findById(@PathVariable Long id) {
        return ResponseEntity.ok(clientService.findById(id));
    }

    @GetMapping("/count")
    @AdminOrOperator
    @Operation(summary = "Count clients")
    public ResponseEntity<Long> count() {
        long count = clientService.countActiveClients();
        return ResponseEntity.ok(count);
    }

    @PostMapping
    @AdminOrOperator
    @Operation(summary = "Create client")
    public ResponseEntity<ClientResponse> create(@Valid @RequestBody ClientRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(clientService.create(request));
    }

    @PutMapping("/{id}")
    @AdminOrOperator
    @Operation(summary = "Update client")
    public ResponseEntity<ClientResponse> update(@PathVariable Long id, @Valid @RequestBody ClientRequest request) {
        return ResponseEntity.ok(clientService.update(id, request));
    }

    @PatchMapping("/{id}/toggle-status")
    @AdminOrOperator
    @Operation(summary = "Toggle client active status")
    public ResponseEntity<ClientResponse> toggleStatus(@PathVariable Long id) {
        return ResponseEntity.ok(clientService.toggleStatus(id));
    }

}

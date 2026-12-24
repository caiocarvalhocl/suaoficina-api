package com.suaoficina.supplier;

import com.suaoficina.client.ClientRequest;
import jakarta.validation.constraints.*;
import lombok.Builder;

@Builder(toBuilder = true)
public record SupplierRequest(
        @NotBlank(message = "Nome é obrigatório") @Size(max = 120, message = "Nome deve ter no máximo 120 caracteres") String name,
        @Size(max = 18, message = "Documento deve ter no máximo 18 caracteres") String document,
        @Size(max = 20, message = "Telefone deve ter no máximo 20 caracteres") String phone,
        @Email(message = "E-mail inválido") @Size(max = 150, message = "E-mail deve ter no máximo 150 caracteres") String email,
        @Size(max = 500, message = "Observações devem ter no máximo 500 caracteres") String notes) {

    public SupplierRequest {
        document = ClientRequest.normalizeDocument(document);
    }
}

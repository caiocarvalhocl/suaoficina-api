package com.suaoficina.user;

import com.suaoficina.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class UserIntegrationTest extends IntegrationTest {

    private User operator;
    private User mechanic;

    @BeforeEach
    void setUp() {
        operator = createUser("operator@test.com", Role.OPERADOR);
        mechanic = createUser("mechanic@test.com", Role.MECANICO);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.EnumSource(Role.class)
    void shouldNormalizeReversalPermissionOnCreation(Role role) throws Exception {
        performAsync(authorized(post("/users"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(java.util.Map.of(
                                "name", "New User", "email", "new@test.com", "role", role, "canReversePayments", true))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.user.canReversePayments").value(role == Role.OPERADOR));
        assertThat(userRepository.findByEmail("new@test.com").orElseThrow().isCanReversePayments())
                .isEqualTo(role == Role.OPERADOR);
    }

    @Test
    @org.junit.jupiter.api.extension.ExtendWith(org.springframework.boot.test.system.OutputCaptureExtension.class)
    void shouldExposeAndUpdateReversalPermission(org.springframework.boot.test.system.CapturedOutput output) throws Exception {
        updatePermission(operator, Role.OPERADOR, true, admin).andExpect(status().isOk())
                .andExpect(jsonPath("$.canReversePayments").value(true));
        mockMvc.perform(get("/users/me").header("Authorization", bearer(operator)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canReversePayments").value(true));
        mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(java.util.Map.of("email", operator.getEmail(), "password", PASSWORD))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.canReversePayments").value(true));
        updatePermission(operator, Role.OPERADOR, false, operator).andExpect(status().isForbidden());
        updatePermission(operator, Role.MECANICO, true, admin).andExpect(status().isOk())
                .andExpect(jsonPath("$.canReversePayments").value(false));
        updatePermission(mechanic, Role.ADMIN, true, admin).andExpect(status().isOk())
                .andExpect(jsonPath("$.canReversePayments").value(false));
        assertThat(output.getAll()).contains("event=USER_REVERSAL_PERMISSION_CHANGED actor=" + admin.getId()
                + " userId=" + operator.getId() + " canReversePayments=true",
                "event=USER_REVERSAL_PERMISSION_CHANGED actor=" + admin.getId()
                + " userId=" + operator.getId() + " canReversePayments=false");
    }

    @Test
    void shouldRestrictCommissionToMechanicsAndAdminUpdates() throws Exception {
        String body = objectMapper.writeValueAsString(java.util.Map.of("name", mechanic.getName(),
                "email", mechanic.getEmail(), "role", Role.MECANICO, "commissionPercent", 15.50));
        mockMvc.perform(authorized(put("/users/{id}", mechanic.getId()))
                .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.commissionPercent").value(15.50));
        mockMvc.perform(get("/users/me").header("Authorization", bearer(mechanic)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.commissionPercent").doesNotExist());
        mockMvc.perform(put("/users/me").header("Authorization", bearer(mechanic))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(java.util.Map.of("name", mechanic.getName(), "email", mechanic.getEmail()))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.commissionPercent").doesNotExist());
        mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(java.util.Map.of("email", mechanic.getEmail(), "password", PASSWORD))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.user.commissionPercent").doesNotExist());
        mockMvc.perform(get("/users/{id}", mechanic.getId()).header("Authorization", bearer(operator)))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/users/{id}", mechanic.getId()).header("Authorization", bearer(mechanic))
                .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        mockMvc.perform(authorized(put("/users/{id}", mechanic.getId()))
                .contentType(MediaType.APPLICATION_JSON).content(body.replace("MECANICO", "OPERADOR")))
                .andExpect(status().isBadRequest());
    }

    private ResultActions updatePermission(User target, Role role, boolean permission, User actor) throws Exception {
        return mockMvc.perform(put("/users/{id}", target.getId()).header("Authorization", bearer(actor))
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(java.util.Map.of("name", target.getName(),
                        "email", target.getEmail(), "role", role, "canReversePayments", permission))));
    }

    @Nested
    @DisplayName("POST /users")
    class Create {

        @Test
        @DisplayName("deve criar usuário com o nível de acesso MECANICO")
        void shouldCreateMechanic() throws Exception {
            performAsync(authorized(post("/users"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"name": "Novo Mecânico", "email": "NOVO@test.com", "role": "MECANICO"}
                            """))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.user.role").value("MECANICO"))
                    .andExpect(jsonPath("$.user.active").value(true))
                    .andExpect(jsonPath("$.emailSent").value(true));

            assertThat(userRepository.findByEmail("novo@test.com").orElseThrow().getRole()).isEqualTo(Role.MECANICO);
        }

        @Test
        @DisplayName("deve recusar um nível de acesso desconhecido")
        void shouldRejectUnknownRole() throws Exception {
            performAsync(authorized(post("/users"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"name": "Novo Usuário", "email": "novo@test.com", "role": "GERENTE"}
                            """))
                    .andExpect(status().isBadRequest());
        }
    }

    @Nested
    @DisplayName("PUT /users/{id}")
    class Update {

        @Test
        @DisplayName("deve permitir que o admin torne um operador mecânico")
        void shouldTurnOperatorIntoMechanic() throws Exception {
            update(operator, "MECANICO")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.role").value("MECANICO"));
        }

        @Test
        @DisplayName("deve permitir que o admin torne um mecânico operador")
        void shouldTurnMechanicIntoOperator() throws Exception {
            update(mechanic, "OPERADOR")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.role").value("OPERADOR"));
        }

        @Test
        @DisplayName("não deve permitir que o admin torne a si mesmo mecânico")
        void shouldBlockAdminFromChangingOwnRoleToMechanic() throws Exception {
            update(admin, "MECANICO")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value("Não é possível alterar seu próprio nível de acesso"));

            assertThat(userRepository.findById(admin.getId()).orElseThrow().getRole()).isEqualTo(Role.ADMIN);
        }

        private ResultActions update(User target, String role) throws Exception {
            return mockMvc.perform(authorized(put("/users/" + target.getId()))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"name\": \"Nome Editado\", \"email\": \"" + target.getEmail()
                            + "\", \"role\": \"" + role + "\"}"));
        }
    }

    @Nested
    @DisplayName("PATCH /users/{id}/toggle-status")
    class ToggleStatus {

        @Test
        @DisplayName("deve permitir ao admin desativar um mecânico")
        void shouldDeactivateMechanic() throws Exception {
            mockMvc.perform(authorized(patch("/users/" + mechanic.getId() + "/toggle-status")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.active").value(false));
        }

        @Test
        @DisplayName("não deve permitir ao admin desativar a própria conta")
        void shouldBlockAdminFromDeactivatingSelf() throws Exception {
            mockMvc.perform(authorized(patch("/users/" + admin.getId() + "/toggle-status")))
                    .andExpect(status().isBadRequest());
        }
    }

    @Nested
    @DisplayName("GET /users")
    class FindAll {

        @Test
        @DisplayName("deve filtrar os usuários pelo nível de acesso")
        void shouldFilterByRole() throws Exception {
            mockMvc.perform(authorized(get("/users")).param("role", "MECANICO"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].email").value("mechanic@test.com"))
                    .andExpect(jsonPath("$.content[0].role").value("MECANICO"));
        }

        @Test
        @DisplayName("deve combinar o filtro de nível de acesso com o de situação")
        void shouldCombineRoleAndActiveFilters() throws Exception {
            User inactiveMechanic = createUser("inactive-mechanic@test.com", Role.MECANICO);
            inactiveMechanic.setActive(false);
            userRepository.save(inactiveMechanic);

            mockMvc.perform(authorized(get("/users")).param("role", "MECANICO").param("active", "true"))
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].email").value("mechanic@test.com"));
            mockMvc.perform(authorized(get("/users")).param("role", "MECANICO").param("active", "false"))
                    .andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].email").value("inactive-mechanic@test.com"));
        }

        @Test
        @DisplayName("deve listar todos os usuários sem o filtro de nível de acesso")
        void shouldListEveryRoleWithoutFilter() throws Exception {
            mockMvc.perform(authorized(get("/users")))
                    .andExpect(jsonPath("$.totalElements").value(3));
        }

        @Test
        @DisplayName("deve recusar um nível de acesso desconhecido no filtro")
        void shouldRejectUnknownRoleFilter() throws Exception {
            mockMvc.perform(authorized(get("/users")).param("role", "GERENTE"))
                    .andExpect(status().isBadRequest());
        }
    }

    @Nested
    @DisplayName("GET /users/mechanics")
    class FindActiveMechanics {

        @Test
        @DisplayName("deve listar só os mecânicos ativos, ordenados por nome, com id e nome")
        void shouldListOnlyActiveMechanicsByName() throws Exception {
            mechanic.setName("Zeca");
            userRepository.save(mechanic);
            User first = createUser("first@test.com", Role.MECANICO);
            first.setName("Abel");
            userRepository.save(first);
            User inactiveMechanic = createUser("inactive-mechanic@test.com", Role.MECANICO);
            inactiveMechanic.setActive(false);
            userRepository.save(inactiveMechanic);

            mockMvc.perform(get("/users/mechanics").header("Authorization", bearer(operator)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(2))
                    .andExpect(jsonPath("$[0].id").value(first.getId()))
                    .andExpect(jsonPath("$[0].name").value("Abel"))
                    .andExpect(jsonPath("$[0].email").doesNotExist())
                    .andExpect(jsonPath("$[1].name").value("Zeca"));
        }

        @Test
        @DisplayName("deve exigir autenticação")
        void shouldRequireAuthentication() throws Exception {
            mockMvc.perform(get("/users/mechanics"))
                    .andExpect(status().isUnauthorized());
        }
    }

    @Nested
    @DisplayName("acesso do mecânico")
    class MechanicAccess {

        @Test
        @DisplayName("deve entrar com e-mail e senha e receber o nível de acesso MECANICO")
        void shouldLoginAsMechanic() throws Exception {
            mockMvc.perform(post("/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"email": "mechanic@test.com", "password": "secret123"}
                            """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.user.role").value("MECANICO"));
        }

        @Test
        @DisplayName("não deve entrar quando o mecânico está inativo")
        void shouldRejectInactiveMechanicLogin() throws Exception {
            mechanic.setActive(false);
            userRepository.save(mechanic);

            mockMvc.perform(post("/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"email": "mechanic@test.com", "password": "secret123"}
                            """))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("deve ler o próprio perfil")
        void shouldReadOwnProfile() throws Exception {
            mockMvc.perform(get("/users/me").header("Authorization", bearer(mechanic)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.role").value("MECANICO"));
        }

        @Test
        @DisplayName("deve consultar as listagens abertas a todos os perfis")
        void shouldReadSharedListings() throws Exception {
            mockMvc.perform(get("/service-orders").header("Authorization", bearer(mechanic)))
                    .andExpect(status().isOk());
            mockMvc.perform(get("/clients").header("Authorization", bearer(mechanic)))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("não deve gerenciar usuários")
        void shouldNotManageUsers() throws Exception {
            mockMvc.perform(get("/users").header("Authorization", bearer(mechanic)))
                    .andExpect(status().isForbidden());
            performAsync(post("/users").header("Authorization", bearer(mechanic))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"name": "Novo Usuário", "email": "novo@test.com"}
                            """))
                    .andExpect(status().isForbidden());
            mockMvc.perform(patch("/users/" + operator.getId() + "/toggle-status")
                    .header("Authorization", bearer(mechanic)))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("deve ignorar o nível de acesso enviado ao editar o próprio perfil")
        void shouldIgnoreRoleOnOwnProfile() throws Exception {
            mockMvc.perform(put("/users/me").header("Authorization", bearer(mechanic))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                            {"name": "Mecânico Editado", "email": "mechanic@test.com", "role": "ADMIN"}
                            """))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.name").value("Mecânico Editado"))
                    .andExpect(jsonPath("$.role").value("MECANICO"));
        }
    }
}

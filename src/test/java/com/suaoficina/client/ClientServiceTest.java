package com.suaoficina.client;

import com.suaoficina.exception.BusinessException;
import com.suaoficina.exception.ResourceNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static com.suaoficina.shared.TestDocuments.CPF;
import static com.suaoficina.shared.TestDocuments.MASKED_CPF;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ClientServiceTest {

    @Mock
    private ClientRepository clientRepository;

    @InjectMocks
    private ClientService clientService;

    private Client client;
    private ClientRequest clientRequest;
    private Pageable pageable;

    @BeforeEach
    void setUp() {
        client = Client.builder()
                .name("João da Silva")
                .documentNumber("")
                .phone("(11) 99999-9999")
                .email("joao@email.com")
                .city("São Paulo")
                .state("SP")
                .active(true)
                .vehicles(Collections.emptyList())
                .build();
        client.setId(1L);

        clientRequest = ClientRequest.builder()
                .name("João da Silva")
                .documentNumber(MASKED_CPF)
                .phone("(11) 99999-9999")
                .email("joao@email.com")
                .city("São Paulo")
                .state("SP")
                .build();

        pageable = PageRequest.of(0, 20);
    }

    @Test
    void defaultsEmailNotificationsAndPreservesExistingOptOut() {
        when(clientRepository.save(any(Client.class))).thenAnswer(invocation -> invocation.getArgument(0));
        var request = clientRequest.toBuilder().documentNumber(null).build();
        assertThat(clientService.create(request).emailNotifications()).isTrue();
        assertThat(clientService.create(request.toBuilder().emailNotifications(false).build()).emailNotifications()).isFalse();
        client.setDocumentNumber(null);
        client.setEmailNotifications(false);
        when(clientRepository.findById(client.getId())).thenReturn(Optional.of(client));
        assertThat(clientService.update(client.getId(), request).emailNotifications()).isFalse();
        assertThat(clientService.update(client.getId(), request.toBuilder().emailNotifications(true).build())
                .emailNotifications()).isTrue();
    }

    @Nested
    @DisplayName("findAll")
    class FindAll {

        @Test
        @DisplayName("deve retornar todos os clientes")
        void shouldReturnAllClients() {
            Page<Client> page = new PageImpl<>(List.of(client));
            when(clientRepository.search("", null, null, null, pageable)).thenReturn(page);

            Page<ClientResponse> result = clientService.findAll(new ClientFilter(null, null, null, null), pageable);

            assertThat(result.getContent()).hasSize(1);
            assertThat(result.getContent().get(0).name()).isEqualTo("João da Silva");
        }

        @Test
        @DisplayName("deve filtrar por status ativo")
        void shouldFilterByActiveStatus() {
            Page<Client> page = new PageImpl<>(List.of(client));
            when(clientRepository.search("", true, null, null, pageable)).thenReturn(page);

            Page<ClientResponse> result = clientService.findAll(new ClientFilter(null, true, null, null), pageable);

            assertThat(result.getContent()).hasSize(1);
            verify(clientRepository).search("", true, null, null, pageable);
        }

        @Test
        @DisplayName("deve buscar por termo")
        void shouldSearchByTerm() {
            Page<Client> page = new PageImpl<>(List.of(client));
            when(clientRepository.search("João", null, null, null, pageable)).thenReturn(page);

            Page<ClientResponse> result = clientService.findAll(new ClientFilter("João", null, null, null), pageable);

            assertThat(result.getContent()).hasSize(1);
            verify(clientRepository).search("João", null, null, null, pageable);
        }
    }

    @Nested
    @DisplayName("create")
    class Create {

        @Test
        @DisplayName("deve criar cliente com sucesso")
        void shouldCreateClientSuccessfully() {
            when(clientRepository.existsByDocumentNumber(MASKED_CPF)).thenReturn(false);
            when(clientRepository.save(any(Client.class))).thenReturn(client);

            ClientResponse result = clientService.create(clientRequest);

            assertThat(result.name()).isEqualTo("João da Silva");
            verify(clientRepository).save(any(Client.class));
        }

        @Test
        @DisplayName("deve criar cliente sem documento")
        void shouldCreateClientWithoutDocument() {
            clientRequest = clientRequest.toBuilder().documentNumber(null).build();
            when(clientRepository.save(any(Client.class))).thenReturn(client);

            ClientResponse result = clientService.create(clientRequest);

            assertThat(result.name()).isEqualTo("João da Silva");
            verify(clientRepository, never()).existsByDocumentNumber(any());
        }

        @ParameterizedTest
        @ValueSource(strings = { "", "   " })
        @DisplayName("deve gravar CPF em branco como nulo")
        void shouldSaveBlankDocumentAsNull(String blank) {
            clientRequest = clientRequest.toBuilder().documentNumber(blank).build();
            when(clientRepository.save(any(Client.class))).thenAnswer(i -> i.getArgument(0));

            clientService.create(clientRequest);

            ArgumentCaptor<Client> saved = ArgumentCaptor.forClass(Client.class);
            verify(clientRepository).save(saved.capture());
            assertThat(saved.getValue().getDocumentNumber()).isNull();
            verify(clientRepository, never()).existsByDocumentNumber(any());
        }

        @Test
        @DisplayName("deve lançar exceção quando documento duplicado")
        void shouldThrowExceptionWhenDocumentDuplicated() {
            when(clientRepository.existsByDocumentNumber(MASKED_CPF)).thenReturn(true);

            assertThatThrownBy(() -> clientService.create(clientRequest))
                    .isInstanceOf(BusinessException.class)
                    .hasMessage("CPF já cadastrado em outro cliente");

            verify(clientRepository, never()).save(any());
        }

        @Test
        void shouldIdentifyDuplicateCnpj() {
            clientRequest = clientRequest.toBuilder().documentNumber(com.suaoficina.shared.TestDocuments.CNPJ).build();
            when(clientRepository.existsByDocumentNumber(com.suaoficina.shared.TestDocuments.MASKED_CNPJ)).thenReturn(true);

            assertThatThrownBy(() -> clientService.create(clientRequest))
                    .isInstanceOf(BusinessException.class)
                    .hasMessage("CNPJ já cadastrado em outro cliente");
            verify(clientRepository, never()).save(any());
        }

        @Test
        @DisplayName("deve recusar documento duplicado digitado sem pontuação")
        void shouldRejectDuplicatedDocumentWithoutPunctuation() {
            clientRequest = clientRequest.toBuilder().documentNumber(CPF).build();
            when(clientRepository.existsByDocumentNumber(MASKED_CPF)).thenReturn(true);

            assertThatThrownBy(() -> clientService.create(clientRequest))
                    .isInstanceOf(BusinessException.class)
                    .hasMessage("CPF já cadastrado em outro cliente");

            verify(clientRepository, never()).save(any());
        }
    }

    @Nested
    @DisplayName("update")
    class Update {

        @ParameterizedTest
        @ValueSource(strings = { "", "   " })
        @DisplayName("deve gravar CPF em branco como nulo ao atualizar")
        void shouldSaveBlankDocumentAsNullOnUpdate(String blank) {
            clientRequest = clientRequest.toBuilder().documentNumber(blank).build();
            when(clientRepository.findById(1L)).thenReturn(Optional.of(client));
            when(clientRepository.save(any(Client.class))).thenAnswer(i -> i.getArgument(0));

            clientService.update(1L, clientRequest);

            ArgumentCaptor<Client> saved = ArgumentCaptor.forClass(Client.class);
            verify(clientRepository).save(saved.capture());
            assertThat(saved.getValue().getDocumentNumber()).isNull();
        }

        @ParameterizedTest
        @ValueSource(strings = { "123.456.789-00", "12345678900" })
        @DisplayName("não deve acusar duplicidade ao manter o próprio documento")
        void shouldNotReportDuplicateForOwnDocument(String document) {
            client.setDocumentNumber("123.456.789-00");
            clientRequest = clientRequest.toBuilder().documentNumber(document).build();
            when(clientRepository.findById(1L)).thenReturn(Optional.of(client));
            when(clientRepository.save(any(Client.class))).thenAnswer(i -> i.getArgument(0));

            ClientResponse result = clientService.update(1L, clientRequest);

            assertThat(result.documentNumber()).isEqualTo("123.456.789-00");
            verify(clientRepository, never()).existsByDocumentNumber(any());
        }

        @Test
        @DisplayName("deve atualizar cliente com sucesso")
        void shouldUpdateClientSuccessfully() {
            when(clientRepository.findById(1L)).thenReturn(Optional.of(client));
            when(clientRepository.save(any(Client.class))).thenReturn(client);

            clientRequest = clientRequest.toBuilder().name("João da Silva Atualizado").build();
            ClientResponse result = clientService.update(1L, clientRequest);

            assertThat(result).isNotNull();
            verify(clientRepository).save(any(Client.class));
        }

        @Test
        @DisplayName("deve lançar exceção quando cliente não encontrado")
        void shouldThrowExceptionWhenClientNotFound() {
            when(clientRepository.findById(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> clientService.update(99L, clientRequest))
                    .isInstanceOf(ResourceNotFoundException.class);
        }
    }

    @Nested
    @DisplayName("toggleStatus")
    class ToggleStatus {

        @Test
        @DisplayName("deve desativar cliente ativo")
        void shouldDeactivateActiveClient() {
            client.setActive(true);
            when(clientRepository.findById(1L)).thenReturn(Optional.of(client));
            when(clientRepository.save(any(Client.class))).thenAnswer(i -> i.getArgument(0));

            ClientResponse result = clientService.toggleStatus(1L);

            assertThat(result.active()).isFalse();
        }

        @Test
        @DisplayName("deve ativar cliente inativo")
        void shouldActivateInactiveClient() {
            client.setActive(false);
            when(clientRepository.findById(1L)).thenReturn(Optional.of(client));
            when(clientRepository.save(any(Client.class))).thenAnswer(i -> i.getArgument(0));

            ClientResponse result = clientService.toggleStatus(1L);

            assertThat(result.active()).isTrue();
        }
    }
}

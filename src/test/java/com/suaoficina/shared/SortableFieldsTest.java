package com.suaoficina.shared;

import com.suaoficina.exception.InvalidSortException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SortableFieldsTest {

    private final SortableFields sortable = SortableFields.of("id", "name", "client.name");

    @Test
    @DisplayName("deve manter a paginação sem ordenação")
    void shouldKeepUnsortedPageable() {
        Pageable pageable = PageRequest.of(2, 15);

        assertThat(sortable.apply(pageable)).isSameAs(pageable);
    }

    @Test
    @DisplayName("deve manter a página e o tamanho e acrescentar o id como desempate")
    void shouldKeepPagingAndAppendIdTiebreaker() {
        Pageable result = sortable.apply(PageRequest.of(2, 15, Sort.by(Sort.Direction.DESC, "name")));

        assertThat(result.getPageNumber()).isEqualTo(2);
        assertThat(result.getPageSize()).isEqualTo(15);
        assertThat(result.getSort().stream().map(order -> order.getProperty() + ":" + order.getDirection()))
                .containsExactly("name:DESC", "id:DESC");
    }

    @Test
    @DisplayName("não deve repetir o id quando ele já é um dos campos")
    void shouldNotRepeatId() {
        Pageable result = sortable.apply(PageRequest.of(0, 10, Sort.by("id").descending()));

        assertThat(result.getSort().stream().map(Sort.Order::getProperty)).containsExactly("id");
    }

    @Test
    @DisplayName("deve aceitar campos de relacionamento e vários campos")
    void shouldAcceptNestedAndMultipleFields() {
        Pageable result = sortable.apply(PageRequest.of(0, 10, Sort.by("client.name", "name")));

        assertThat(result.getSort().stream().map(Sort.Order::getProperty))
                .containsExactly("client.name", "name", "id");
    }

    @Test
    @DisplayName("deve deixar os valores nulos por último e ignorar a caixa")
    void shouldPutNullsLastAndIgnoreCase() {
        Pageable result = sortable.apply(PageRequest.of(0, 10, Sort.by(Sort.Order.asc("name").ignoreCase())));

        Sort.Order requested = result.getSort().getOrderFor("name");
        assertThat(requested.getNullHandling()).isEqualTo(Sort.NullHandling.NULLS_LAST);
        assertThat(requested.isIgnoreCase()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = { "nope", "passwordHash", "Name", "name.nope", "length(name)", "client" })
    @DisplayName("deve rejeitar campo fora da lista")
    void shouldRejectUnknownField(String property) {
        Pageable pageable = PageRequest.of(0, 10, Sort.by(Sort.Order.asc("name"), Sort.Order.asc(property)));

        assertThatThrownBy(() -> sortable.apply(pageable)).isInstanceOf(InvalidSortException.class);
    }
}

package com.suaoficina.report;

import com.suaoficina.exception.BusinessException;
import com.suaoficina.sale.SaleRepository;
import com.suaoficina.sale.SaleTotals;
import com.suaoficina.serviceorder.CompletedItemCostTotals;
import com.suaoficina.serviceorder.CompletedOrderTotals;
import com.suaoficina.serviceorder.ServiceOrderItemRepository;
import com.suaoficina.serviceorder.ServiceOrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RevenueReportServiceTest {

    private static final LocalDate START = LocalDate.of(2026, 3, 1);
    private static final LocalDate END = LocalDate.of(2026, 3, 31);

    @Mock
    private ServiceOrderRepository serviceOrderRepository;

    @Mock
    private ServiceOrderItemRepository serviceOrderItemRepository;

    private RevenueReportService service;

    @Mock
    private SaleRepository saleRepository;

    @BeforeEach
    void setUp() {
        service = new RevenueReportService(serviceOrderRepository, serviceOrderItemRepository, saleRepository);
    }

    @Nested
    @DisplayName("revenue")
    class Revenue {

        @Test
        @DisplayName("deve consultar do início do primeiro dia até o início do dia seguinte ao último")
        void shouldQueryFromStartOfFirstDayUntilStartOfDayAfterLast() {
            stubTotals(orders(0, "0", "0", "0", "0"), costs("0", 0, 0));

            service.revenue(START, END);

            ArgumentCaptor<LocalDateTime> start = ArgumentCaptor.forClass(LocalDateTime.class);
            ArgumentCaptor<LocalDateTime> end = ArgumentCaptor.forClass(LocalDateTime.class);
            verify(serviceOrderRepository).totalsOfCompletedBetween(start.capture(), end.capture());
            assertThat(start.getValue()).isEqualTo(LocalDateTime.of(2026, 3, 1, 0, 0));
            assertThat(end.getValue()).isEqualTo(LocalDateTime.of(2026, 4, 1, 0, 0));
            verify(serviceOrderItemRepository).costTotalsOfCompletedBetween(start.getValue(), end.getValue());
        }

        @Test
        @DisplayName("deve aceitar um período de um único dia")
        void shouldAcceptSingleDayPeriod() {
            stubTotals(orders(0, "0", "0", "0", "0"), costs("0", 0, 0));

            RevenueReportResponse result = service.revenue(START, START);

            assertThat(result.startDate()).isEqualTo(START);
            assertThat(result.endDate()).isEqualTo(START);
        }

        @Test
        @DisplayName("deve calcular o ticket médio com duas casas e arredondamento para cima")
        void shouldRoundAverageTicketHalfUp() {
            stubTotals(orders(3, "100.00", "50.00", "0.00", "150.00"), costs("0", 0, 0));

            assertThat(service.revenue(START, END).averageTicket()).isEqualTo(new BigDecimal("50.00"));

            stubTotals(orders(3, "100.00", "100.00", "0.00", "200.00"), costs("0", 0, 0));
            assertThat(service.revenue(START, END).averageTicket()).isEqualTo(new BigDecimal("66.67"));

            stubTotals(orders(3, "100.00", "0.00", "0.00", "100.00"), costs("0", 0, 0));
            assertThat(service.revenue(START, END).averageTicket()).isEqualTo(new BigDecimal("33.33"));
        }

        @Test
        @DisplayName("deve devolver tudo zerado, sem erro de divisão, quando não há ordens")
        void shouldReturnZeroesWhenThereAreNoOrders() {
            stubTotals(new CompletedOrderTotals(null, null, null, null, null), new CompletedItemCostTotals(null, null, null));

            RevenueReportResponse result = service.revenue(START, END);

            assertThat(result.orderCount()).isZero();
            assertThat(result.totalRevenue()).isEqualTo(new BigDecimal("0.00"));
            assertThat(result.averageTicket()).isEqualTo(new BigDecimal("0.00"));
            assertThat(result.servicesAmount()).isEqualTo(new BigDecimal("0.00"));
            assertThat(result.partsAmount()).isEqualTo(new BigDecimal("0.00"));
            assertThat(result.discountAmount()).isEqualTo(new BigDecimal("0.00"));
            assertThat(result.costAmount()).isEqualTo(new BigDecimal("0.00"));
            assertThat(result.marginAmount()).isEqualTo(new BigDecimal("0.00"));
            assertThat(result.itemsWithUnknownCost()).isZero();
            assertThat(result.ordersWithUnknownCost()).isZero();
        }

        @Test
        @DisplayName("deve separar serviços, peças e descontos e calcular a margem conhecida")
        void shouldSplitAmountsAndCalculateKnownMargin() {
            stubTotals(orders(2, "300.00", "200.00", "20.00", "480.00"), costs("120.00", 3, 2));

            RevenueReportResponse result = service.revenue(START, END);

            assertThat(result.orderCount()).isEqualTo(2);
            assertThat(result.totalRevenue()).isEqualByComparingTo("480.00");
            assertThat(result.servicesAmount()).isEqualByComparingTo("300.00");
            assertThat(result.partsAmount()).isEqualByComparingTo("200.00");
            assertThat(result.discountAmount()).isEqualByComparingTo("20.00");
            assertThat(result.costAmount()).isEqualByComparingTo("120.00");
            assertThat(result.marginAmount()).isEqualByComparingTo("360.00");
            assertThat(result.itemsWithUnknownCost()).isEqualTo(3);
            assertThat(result.ordersWithUnknownCost()).isEqualTo(2);
        }

        @Test
        @DisplayName("deve somar as vendas à receita combinada sem alterar os totais de OS")
        void shouldCombineCounterSaleRevenue() {
            stubTotals(orders(2, "300.00", "200.00", "20.00", "480.00"), costs("120.00", 3, 2));
            when(saleRepository.totalsBetween(any(), any())).thenReturn(new SaleTotals(3, new BigDecimal("150.00")));
            var result = service.revenue(START, END);
            assertThat(result.orderCount()).isEqualTo(2);
            assertThat(result.totalRevenue()).isEqualByComparingTo("480.00");
            assertThat(result.salesCount()).isEqualTo(3);
            assertThat(result.salesRevenue()).isEqualByComparingTo("150.00");
            assertThat(result.combinedRevenue()).isEqualByComparingTo("630.00");
        }

        @Test
        @DisplayName("deve exigir a data inicial")
        void shouldRequireStartDate() {
            assertThatThrownBy(() -> service.revenue(null, END))
                    .isInstanceOf(BusinessException.class)
                    .hasMessage("Data inicial é obrigatória");

            verifyNoInteractions(serviceOrderRepository, serviceOrderItemRepository);
        }

        @Test
        @DisplayName("deve exigir a data final")
        void shouldRequireEndDate() {
            assertThatThrownBy(() -> service.revenue(START, null))
                    .isInstanceOf(BusinessException.class)
                    .hasMessage("Data final é obrigatória");

            verifyNoInteractions(serviceOrderRepository, serviceOrderItemRepository);
        }

        @Test
        @DisplayName("não deve aceitar data inicial posterior à final")
        void shouldRejectStartAfterEnd() {
            assertThatThrownBy(() -> service.revenue(END, START))
                    .isInstanceOf(BusinessException.class)
                    .hasMessage("A data inicial não pode ser posterior à data final");

            verifyNoInteractions(serviceOrderRepository, serviceOrderItemRepository);
        }
    }

    private void stubTotals(CompletedOrderTotals orders, CompletedItemCostTotals costs) {
        when(saleRepository.totalsBetween(any(), any())).thenReturn(new SaleTotals(0, BigDecimal.ZERO));
        when(serviceOrderRepository.totalsOfCompletedBetween(any(), any())).thenReturn(orders);
        when(serviceOrderItemRepository.costTotalsOfCompletedBetween(any(), any())).thenReturn(costs);
    }

    private CompletedOrderTotals orders(long count, String services, String parts, String discount, String total) {
        return new CompletedOrderTotals(count, new BigDecimal(services), new BigDecimal(parts),
                new BigDecimal(discount), new BigDecimal(total));
    }

    private CompletedItemCostTotals costs(String knownCost, long items, long orders) {
        return new CompletedItemCostTotals(new BigDecimal(knownCost), items, orders);
    }
}

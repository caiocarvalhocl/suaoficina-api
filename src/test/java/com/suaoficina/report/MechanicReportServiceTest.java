package com.suaoficina.report;

import com.suaoficina.serviceorder.MechanicProductivityTotals;
import com.suaoficina.serviceorder.ServiceOrderRepository;
import com.suaoficina.user.Role;
import com.suaoficina.user.User;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class MechanicReportServiceTest {

    @Test
    void calculatesAverageUsingOnlyApprovedOrders() {
        var repository = mock(ServiceOrderRepository.class);
        var approved = group(3, 2, "10800");
        var legacy = group(4, 0, "0");
        LocalDate day = LocalDate.of(2026, 3, 10);
        when(repository.productivityOfCompletedBetween(day.atStartOfDay(), day.plusDays(1).atStartOfDay(), null))
                .thenReturn(List.of(approved, legacy));

        var response = new MechanicReportService(repository).mechanics(day, day, User.builder().role(Role.ADMIN).build());

        assertThat(response.mechanics().getFirst().averageCompletionHours()).isEqualByComparingTo("1.5");
        assertThat(response.mechanics().getLast().averageCompletionHours()).isNull();
        assertThat(response.totals().completedOrders()).isEqualTo(7);
        assertThat(response.totals().averageCompletionHours()).isEqualByComparingTo("1.5");
    }

    private MechanicProductivityTotals group(long completed, long approved, String seconds) {
        var group = mock(MechanicProductivityTotals.class);
        when(group.getCompletedOrders()).thenReturn(completed);
        when(group.getApprovedOrders()).thenReturn(approved);
        when(group.getCompletionSeconds()).thenReturn(new BigDecimal(seconds));
        when(group.getLaborRevenue()).thenReturn(BigDecimal.ZERO);
        when(group.getTotalRevenue()).thenReturn(BigDecimal.ZERO);
        return group;
    }
}

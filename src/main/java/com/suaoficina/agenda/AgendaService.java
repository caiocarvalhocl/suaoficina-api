package com.suaoficina.agenda;

import com.suaoficina.exception.BusinessException;
import com.suaoficina.serviceorder.ServiceOrderRepository;
import com.suaoficina.serviceorder.ServiceOrderStatus;
import com.suaoficina.user.Role;
import com.suaoficina.user.User;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AgendaService {
    private static final List<ServiceOrderStatus> ACTIVE = List.of(ServiceOrderStatus.QUOTE,
            ServiceOrderStatus.OPEN, ServiceOrderStatus.IN_PROGRESS, ServiceOrderStatus.WAITING_PARTS);

    private final ServiceOrderRepository orders;
    private final Clock clock;

    @Transactional(readOnly = true)
    public AgendaResponse find(LocalDate from, LocalDate to, User user) {
        if (from == null || to == null) {
            throw new BusinessException("As datas inicial e final da agenda são obrigatórias");
        }
        if (to.isBefore(from)) {
            throw new BusinessException("A data inicial da agenda não pode ser posterior à data final");
        }
        if (ChronoUnit.DAYS.between(from, to) >= 62) {
            throw new BusinessException("O período da agenda não pode exceder 62 dias");
        }
        boolean mechanic = user.getRole() == Role.MECANICO;
        Long responsibleId = mechanic ? user.getId() : null;
        LocalDate today = LocalDate.now(clock);
        var grouped = orders.agendaOrders(ACTIVE, responsibleId, from.atStartOfDay(),
                        to.plusDays(1).atStartOfDay(), mechanic, Pageable.unpaged())
                .stream().collect(Collectors.groupingBy(order -> order.expectedDeliveryAt().toLocalDate()));
        var days = from.datesUntil(to.plusDays(1))
                .map(date -> new AgendaResponse.Day(date, grouped.getOrDefault(date, List.of())))
                .toList();
        var overdue = orders.agendaOrders(ACTIVE, responsibleId, null, today.atStartOfDay(), mechanic,
                PageRequest.of(0, 50));
        var counts = counts(today, responsibleId);
        return new AgendaResponse(from, to, days, overdue, counts.overdueCount(), counts.unscheduledCount());
    }

    @Transactional(readOnly = true)
    public AgendaCounts counts(User user) {
        return counts(LocalDate.now(clock), user.getRole() == Role.MECANICO ? user.getId() : null);
    }

    private AgendaCounts counts(LocalDate today, Long responsibleId) {
        return orders.agendaCounts(ACTIVE, responsibleId, today.atStartOfDay(), today.plusDays(1).atStartOfDay());
    }
}

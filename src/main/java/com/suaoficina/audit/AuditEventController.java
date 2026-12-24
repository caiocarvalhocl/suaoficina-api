package com.suaoficina.audit;

import com.suaoficina.shared.DatePeriod;
import com.suaoficina.shared.SortableFields;
import com.suaoficina.user.User;
import com.suaoficina.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/audit-events")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AuditEventController {
    private static final SortableFields SORTABLE_FIELDS = SortableFields.of("id", "occurredAt", "event", "actorId", "ip");
    private final AuditEventRepository events;
    private final UserRepository users;

    @GetMapping
    public Page<AuditResponse> list(
            @PageableDefault(size = 20, sort = "occurredAt", direction = Sort.Direction.DESC) Pageable pageable,
            @RequestParam(required = false) String event,
            @RequestParam(required = false) Long actorId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        DatePeriod period = DatePeriod.of(from, to, "auditoria");
        var page = events.search(event, actorId, period.start(), period.endExclusive(), SORTABLE_FIELDS.apply(pageable));
        var ids = page.getContent().stream().map(AuditEvent::getActorId).filter(Objects::nonNull).distinct().toList();
        var names = users.findAllById(ids).stream().collect(Collectors.toMap(User::getId, User::getName));
        return page.map(a -> new AuditResponse(a.getId(), a.getOccurredAt(), a.getEvent(), a.getActorId(),
                names.get(a.getActorId()), a.getIp(), a.getDetails()));
    }

    @GetMapping("/types")
    public List<String> types() {
        return events.findTypes();
    }

    public record AuditResponse(Long id, LocalDateTime occurredAt, String event, Long actorId,
            String actorName, String ip, String details) {
    }
}

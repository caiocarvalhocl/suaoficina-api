package com.suaoficina.serviceorder;

import com.suaoficina.auth.AdminOrOperator;
import com.suaoficina.user.User;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.AsyncTaskExecutor;
import org.springframework.web.context.request.async.WebAsyncTask;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDateTime;

@RestController
@RequestMapping("/service-orders/{id}/quote-link")
public class QuoteLinkController {
    private final QuoteLinkService links;
    private final OrderNotificationService notifications;
    private final AsyncTaskExecutor emailExecutor;

    public QuoteLinkController(QuoteLinkService links, OrderNotificationService notifications,
            @Qualifier("orderNotificationExecutor") AsyncTaskExecutor emailExecutor) {
        this.links = links;
        this.notifications = notifications;
        this.emailExecutor = emailExecutor;
    }

    @PostMapping
    @AdminOrOperator
    public WebAsyncTask<ResponseEntity<CreatedResponse>> create(@PathVariable Long id, @AuthenticationPrincipal User user) {
        var created = links.create(id, user);
        return new WebAsyncTask<>(30000L, emailExecutor, () -> {
            boolean emailSent = notifications.send(created.message());
            return ResponseEntity.status(HttpStatus.CREATED).header("Cache-Control", "no-store")
                    .body(new CreatedResponse(created.link(), created.expiresAt(), emailSent));
        });
    }

    @GetMapping
    @AdminOrOperator
    public QuoteLinkService.State state(@PathVariable Long id) {
        return links.state(id);
    }

    public record CreatedResponse(String link, LocalDateTime expiresAt, boolean emailSent) {
    }
}

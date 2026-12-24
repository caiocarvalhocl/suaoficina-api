package com.suaoficina.user;

import com.suaoficina.shared.RecordDeletionService;
import com.suaoficina.auth.AuthResponse;
import com.suaoficina.auth.RefreshCookie;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import com.suaoficina.exception.GlobalExceptionHandler.ErrorResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.AsyncTaskExecutor;
import org.springframework.web.context.request.async.WebAsyncTask;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/users")
@Tag(name = "Users", description = "User management")
public class UserController {
    private final UserService userService;
    private final RecordDeletionService recordDeletionService;
    private final AsyncTaskExecutor emailExecutor;
    private final RefreshCookie refreshCookie;

    public UserController(UserService userService, RecordDeletionService recordDeletionService,
            @Qualifier("orderNotificationExecutor") AsyncTaskExecutor emailExecutor, RefreshCookie refreshCookie) {
        this.userService = userService;
        this.recordDeletionService = recordDeletionService;
        this.emailExecutor = emailExecutor;
        this.refreshCookie = refreshCookie;
    }


    @GetMapping("/me")
    @Operation(summary = "Get current user profile")
    public ResponseEntity<UserResponse> getMyProfile(@AuthenticationPrincipal User currentUser) {
        return ResponseEntity.ok(UserResponse.fromEntity(currentUser, currentUser.getRole() == Role.ADMIN));
    }

    @PutMapping("/me")
    @Operation(summary = "Update current user profile")
    public ResponseEntity<UserResponse> updateMyProfile(
            @AuthenticationPrincipal User currentUser,
            @Valid @RequestBody UpdateMyProfileRequest request) {
        return ResponseEntity.ok(userService.updateMyProfile(currentUser.getId(), request));
    }

    @PatchMapping("/me/password")
    @Operation(summary = "Change current user password",
            description = "Ends every other session, clears the temporary password requirement and returns a new access token and refresh cookie")
    public ResponseEntity<AuthResponse> changeMyPassword(
            @AuthenticationPrincipal User currentUser,
            @Valid @RequestBody ChangeMyPasswordRequest request) {
        return refreshCookie.sessionResponse(
                userService.changeMyPassword(currentUser.getId(), request.currentPassword(), request.newPassword()));
    }

    @GetMapping("/mechanics")
    @Operation(summary = "List active mechanics",
            description = "Active users with the MECANICO role, ordered by name, for choosing the responsible of a service order")
    public ResponseEntity<List<MechanicResponse>> findActiveMechanics() {
        return ResponseEntity.ok(userService.findActiveMechanics());
    }


    @GetMapping
    @Operation(summary = "List users",
            description = "role is ADMIN, OPERADOR or MECANICO; createdFrom and createdTo (yyyy-MM-dd, inclusive) "
                    + "filter by registration date; sort accepts id, name, email, role, active and createdAt")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Page<UserResponse>> findAll(
            @PageableDefault(size = 20, sort = "name") Pageable pageable,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Boolean active,
            @RequestParam(required = false) Role role,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate createdFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate createdTo) {
        return ResponseEntity.ok(userService.findAll(new UserFilter(search, active, role, createdFrom, createdTo),
                pageable));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Find user by ID")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<UserResponse> findById(@PathVariable Long id) {
        return ResponseEntity.ok(userService.findById(id));
    }

    @PostMapping
    @Operation(summary = "Create new user and send temporary password")
    @ApiResponse(responseCode = "201", description = "User created, including email delivery result")
    @ApiResponse(responseCode = "400", description = "Invalid data or duplicate e-mail", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Administrator access required", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("hasRole('ADMIN')")
    public WebAsyncTask<ResponseEntity<UserCreationResponse>> create(@Valid @RequestBody UserRequest request) {
        return new WebAsyncTask<>(30000L, emailExecutor,
                () -> ResponseEntity.status(HttpStatus.CREATED).body(userService.create(request)));
    }

    @PostMapping("/{id}/temporary-password")
    @Operation(summary = "Resend temporary password", description = "Revokes existing sessions and sends a new temporary password")
    @ApiResponse(responseCode = "200", description = "Temporary password generated, including email delivery result")
    @ApiResponse(responseCode = "400", description = "Inactive user", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Administrator access required", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "User not found", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @PreAuthorize("hasRole('ADMIN')")
    public WebAsyncTask<ResponseEntity<EmailSentResponse>> resendTemporaryPassword(@PathVariable Long id,
            @AuthenticationPrincipal User currentUser) {
        return new WebAsyncTask<>(30000L, emailExecutor,
                () -> ResponseEntity.ok(userService.resendTemporaryPassword(id, currentUser.getId())));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update user")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<UserResponse> update(@PathVariable Long id, @Valid @RequestBody UserUpdateRequest request,
            @AuthenticationPrincipal User currentUser) {
        return ResponseEntity.ok(userService.update(id, request, currentUser.getId()));
    }

    @PatchMapping("/{id}/toggle-status")
    @Operation(summary = "Toggle user active status")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<UserResponse> toggleStatus(@PathVariable Long id, @AuthenticationPrincipal User currentUser) {
        return ResponseEntity.ok(userService.toggleStatus(id, currentUser.getId()));
    }

    @PatchMapping("/{id}/password")
    @Operation(summary = "Change user password (admin)",
            description = "Sets the password without the current one and ends every session of that user")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Map<String, String>> changePassword(@PathVariable Long id,
            @Valid @RequestBody ChangePasswordRequest request) {
        userService.changePassword(id, request.password());
        return ResponseEntity.ok(Map.of("message", "Senha alterada com sucesso"));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Delete user")
    @ApiResponse(responseCode = "204", description = "User deleted")
    @ApiResponse(responseCode = "404", description = "User not found", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "Deletion blocked", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "400", description = "Cannot delete own user", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public ResponseEntity<Void> delete(@PathVariable Long id, @AuthenticationPrincipal User currentUser) {
        recordDeletionService.deleteUser(id, currentUser.getId());
        return ResponseEntity.noContent().build();
    }
}

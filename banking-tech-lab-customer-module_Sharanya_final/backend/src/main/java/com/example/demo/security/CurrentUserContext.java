package com.example.demo.security;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Optional;

/**
 * B4.3 — Service-layer role filtering.
 *
 * <p>URL-pattern rules ({@code SecurityConfig}) and {@code @PreAuthorize}
 * answer "is this caller allowed to hit this endpoint at all?" They can't
 * answer the finer-grained question several endpoints in the swagger
 * contract need: "given that the caller IS allowed here, which ROWS may
 * they see or touch?" — e.g. {@code GET /api/customer/profile}: any
 * {@code CUSTOMER} may call it, but each one may only ever see their own
 * record, never one they picked via a path/query parameter.
 *
 * <p>This class is the single place that resolves "who is making this call,
 * and with what role" out of the {@link SecurityContextHolder}, so that
 * question is answered identically everywhere it's asked. It reads exactly
 * the {@code Authentication} that {@link JwtAuthenticationFilter} populated
 * from the validated JWT's subject (username) and {@code role} claim — see
 * {@link JwtService#generateToken(String, String)} and
 * {@code docs/ROLE_CLAIM_FORMAT.md} for the exact claim shape.
 *
 * <p><b>Intended usage by other modules</b> (per the WBS: "Needed by
 * Sharanya (Customer) and Mahathi (Integration)"): a service method for a
 * self-service endpoint calls {@link #requireOwnerOrElevated(String, Role...)}
 * with the resource's owning username and the roles allowed to act on
 * behalf of anyone, e.g.
 *
 * <pre>{@code
 * // Sharanya's future CustomerService, once /api/customer/profile exists:
 * currentUserContext.requireOwnerOrElevated(
 *         customer.getOwningUsername(), Role.BANK_OFFICER, Role.ADMIN);
 * }</pre>
 *
 * This throws {@link org.springframework.security.access.AccessDeniedException},
 * which {@link JwtAccessDeniedHandler} already turns into the standard 403
 * body — no new exception handling needed by the caller.
 */
@Component
public class CurrentUserContext {

    /** Username (JWT subject) of the caller making the current request, if any. */
    public Optional<String> getCurrentUsername() {
        return currentAuthentication().map(Authentication::getName);
    }

    /**
     * Role of the caller making the current request, parsed back out of
     * their {@code ROLE_<role>} authority (the same authority
     * {@link JwtAuthenticationFilter} derived from the JWT's "role" claim).
     * Empty if there's no authenticated caller or the authority doesn't
     * match a known {@link Role}.
     */
    public Optional<Role> getCurrentRole() {
        return currentAuthentication()
                .flatMap(auth -> auth.getAuthorities().stream()
                        .map(GrantedAuthority::getAuthority)
                        .filter(a -> a.startsWith("ROLE_"))
                        .map(a -> a.substring("ROLE_".length()))
                        .findFirst())
                .flatMap(this::tryParseRole);
    }

    /** True if the caller is authenticated and holds exactly this role. */
    public boolean hasRole(Role role) {
        return getCurrentRole().filter(role::equals).isPresent();
    }

    /**
     * Enforces "the caller must own this resource, OR hold one of the
     * elevated roles that may act on behalf of anyone" — the exact rule the
     * swagger contract states for endpoints like
     * {@code GET /api/customer/{custId}/names} ("CUSTOMER (self only),
     * BANK_OFFICER, ADMIN").
     *
     * @param ownerUsername the username that owns the resource being accessed
     * @param elevatedRoles roles that bypass the ownership check entirely
     *                      (typically {@code BANK_OFFICER}, {@code ADMIN})
     * @throws org.springframework.security.access.AccessDeniedException if
     *         the caller is neither the owner nor holds an elevated role
     */
    public void requireOwnerOrElevated(String ownerUsername, Role... elevatedRoles) {
        Optional<Role> currentRole = getCurrentRole();
        boolean isElevated = currentRole.isPresent()
                && Arrays.asList(elevatedRoles).contains(currentRole.get());
        boolean isOwner = getCurrentUsername().isPresent()
                && getCurrentUsername().get().equals(ownerUsername);

        if (!isElevated && !isOwner) {
            throw new AccessDeniedException(
                    "Caller may only access their own resource, or must hold an elevated role");
        }
    }

    private Optional<Authentication> currentAuthentication() {
        return Optional.ofNullable(SecurityContextHolder.getContext().getAuthentication())
                .filter(Authentication::isAuthenticated);
    }

    private Optional<Role> tryParseRole(String value) {
        try {
            return Optional.of(Role.fromString(value));
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
    }
}

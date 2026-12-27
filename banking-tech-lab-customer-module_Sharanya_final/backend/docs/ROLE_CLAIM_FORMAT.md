# Role Claim Format (B4.1)

Owner: Pranjay — Authorization / RBAC Backend.
Consumers: Sharanya (Customer module), Mahathi (Login/Session), Agastya
(Cross-Service Integration).

This is the contract for what's inside the JWT issued by
`POST /api/auth/login`, and how a role travels from that token into
Spring Security's authorization checks. Everything below is implemented in
`com.example.demo.security` (`JwtService`, `JwtAuthenticationFilter`,
`Role`, `CurrentUserContext`).

## 1. The three roles

Defined once, as an enum, in `com.example.demo.security.Role`:

```
CUSTOMER | BANK_OFFICER | ADMIN
```

This matches the `Role` schema in `docs/cust_auth_swagger_api.yaml` exactly
(`enum: [CUSTOMER, BANK_OFFICER, ADMIN]`). See `Role`'s own Javadoc for why
this is an application-level enum rather than a database lookup table
(A3.1) — in short, the ER diagram models `AUTH_USERS.USR_ROLE` as a plain
`VARCHAR(20)` business field, not a `CUSTOMER_CATEGORY`-style reference
entity, so there's nothing to model as a JPA relationship.

## 2. What's inside the JWT

Issued by `JwtService.generateToken(username, role)`:

| JWT part            | Value                                              |
|----------------------|-----------------------------------------------------|
| `sub` (subject)      | the account's username (`AUTH_USERS.USR_USERNAME`) |
| `role` (custom claim)| the account's role, as a plain string — one of `CUSTOMER`, `BANK_OFFICER`, `ADMIN` |
| `iat` / `exp`        | issued-at / expiry, per `jwt.expiration-ms`        |
| signature            | HMAC-SHA, key derived from `jwt.secret` (Base64 >= 32 bytes, or any plain-text passphrase hashed with SHA-256) |

Example decoded payload:

```json
{
  "sub": "officer01",
  "role": "BANK_OFFICER",
  "iat": 1758160000,
  "exp": 1758196000
}
```

The `role` claim is a **flat string**, not an array — each account has
exactly one role (matches `AUTH_USERS.USR_ROLE` being a single column, not
a many-to-many roles table).

## 3. How the role claim becomes an authorization decision

1. The client sends the JWT as `Authorization: Bearer <token>` on every
   request after login.
2. `JwtAuthenticationFilter` validates the signature/expiry
   (`JwtService.parseToken`), reads `sub` and `role` off the claims, and
   populates the `SecurityContext` with:
   - principal name = the `sub` (username)
   - exactly one `GrantedAuthority` = `"ROLE_" + role` (e.g. `ROLE_ADMIN`)
3. From there, two independent layers can check it (B3.4/B4.2 — kept as
   defense in depth, not redundancy for its own sake):
   - **URL-pattern rules** in `SecurityConfig` (`.hasRole("ADMIN")` etc.) —
     decides access before the request is even routed to a controller.
   - **Method-level `@PreAuthorize`** on the controller method itself
     (`@PreAuthorize("hasRole('ADMIN')")`) — the same check, stated right
     next to the code it protects, enabled via `@EnableMethodSecurity`.
4. For row-level ("can THIS caller touch THIS record") checks that a URL
   pattern or a role name alone can't express — e.g. "a CUSTOMER may only
   ever see their own profile" — call `CurrentUserContext` from the
   service layer (B4.3). It resolves the same `sub`/`role` back out of the
   `SecurityContext` that step 2 populated, so nothing re-parses the JWT.

## 4. What Sharanya's Customer module needs from this

Every `/api/customer/**` endpoint in `docs/cust_auth_swagger_api.yaml`
already states its required role(s) in its `description` (e.g. "Required
role: `CUSTOMER` (self only), `BANK_OFFICER`, `ADMIN`"). Once those
controllers exist:

- Apply `@PreAuthorize("hasAnyRole('CUSTOMER','BANK_OFFICER','ADMIN')")` (or
  the narrower role set the swagger doc states) on each method, exactly
  like `AuthController.createUser()` does today.
- For "self only" rules, call
  `currentUserContext.requireOwnerOrElevated(ownerUsername, Role.BANK_OFFICER, Role.ADMIN)`
  inside the service method, using the customer record's owning username
  (`AUTH_USERS.USR_USERNAME` via `CUSTOMER_DETAILS.USR_ID`) as
  `ownerUsername`. **Never** resolve "which customer" from a path/query
  parameter for a `CUSTOMER` caller — always resolve it from
  `currentUserContext.getCurrentUsername()`, per the swagger contract's
  global note.

## 5. What Mahathi's Login/Session and Agastya's Integration layer need

- The `role` returned in `LoginResponse.role` and embedded in the JWT is
  always exactly one of the three `Role` enum values — safe to switch on
  directly in frontend routing or integration logic, no normalization
  needed.
- `CurrentUserContext.getCurrentRole()` / `getCurrentUsername()` are the
  supported way to read "who is this request from, and what can they do"
  anywhere downstream of the security filter chain — prefer it over
  re-reading `SecurityContextHolder` directly, so role-resolution logic
  stays in one place if the claim format ever changes.

# Auth Module — Setup & Testing Guide

Covers the Login/Auth module: registration, login, JWT issuance, role-based
access control, and admin-provisioned accounts. See `docs/cust_auth_swagger_api.yaml`
for the full API contract (merged with the Customer module's contract — every
endpoint states its required role directly in its description).

Roles: `CUSTOMER`, `BANK_OFFICER`, `ADMIN`. Customers self-register.
`BANK_OFFICER` and `ADMIN` accounts are only ever created by an existing
`ADMIN`, through `POST /api/auth/users` — except for the very first `ADMIN`,
which is created automatically on startup (see below).

## Authorization / RBAC backend (Pranjay)

The role model and the enforcement mechanisms it depends on live in
`com.example.demo.security`:

- **`Role`** — the `CUSTOMER` / `BANK_OFFICER` / `ADMIN` enum (A3.1). See its
  Javadoc for why this is an enum rather than a database lookup table.
- **`JwtService`** / **`JwtAuthenticationFilter`** — mint and validate the
  JWT, embedding the role as a claim and turning it into a `ROLE_<role>`
  Spring Security authority on every request (B3.5/B3.6). Exact claim shape:
  `docs/ROLE_CLAIM_FORMAT.md` (B4.1).
- **`SecurityConfig`** — URL-pattern authorization rules, plus
  `@EnableMethodSecurity` (B3.4/B4.2).
- **`@PreAuthorize`** on `AuthController.createUser()` — method-level
  authorization stated right next to the endpoint it protects, as
  defense-in-depth alongside the URL-pattern rule (B4.2).
- **`CurrentUserContext`** — the shared service-layer utility for
  "self-only" row-level checks (e.g. "a `CUSTOMER` may only see their own
  record") that a role name or URL pattern alone can't express (B4.3).
  This is what Sharanya's Customer module and Agastya's integration layer
  are expected to call once `/api/customer/**` exists — see
  `docs/ROLE_CLAIM_FORMAT.md` §4 for exactly how (B4.4).

`UserManagementSecurityIntegrationTest` exercises all three roles against
both authorization layers end to end; `CurrentUserContextTest` unit-tests
role resolution and self-only enforcement in isolation.

## 1. Configure MySQL

By default the app expects MySQL on `localhost:3306` with a `banking_db`
database (auto-created if missing). Either run MySQL locally with those
defaults, or override via environment variables:

| Variable      | Default     |
|---------------|-------------|
| `DB_HOST`     | `localhost` |
| `DB_USERNAME` | `root`      |
| `DB_PASSWORD` | *(empty)*   |

Hibernate creates/updates tables automatically (`ddl-auto=update`) — no
manual schema setup needed.

## Email verification for customer registration

On the registration page, the customer selects **Send OTP** beside the email
field. The code entry and **Verify OTP** control appear directly below it.
`POST /api/auth/email-otp/send` sends a six-digit code, and
`POST /api/auth/email-otp/verify` returns a short-lived one-time registration
token. `POST /api/auth/register` requires that token for the same email before
creating the account. Codes expire after 10 minutes, are stored only as
password hashes, and allow five guesses. A new code can be requested once per
minute. The verification token is also stored only as a password hash and is
consumed by registration.

SMTP host, port and sender are configured in `src/main/resources/application.properties`.
The Gmail App Password is **not** stored in the project: set `SMTP_PASSWORD` (or let
`start-with-gmail.ps1` prompt for it), otherwise OTP emails cannot be sent:

| Variable | Purpose |
|---|---|
| `SMTP_HOST` | Gmail SMTP server (`smtp.gmail.com`) |
| `SMTP_PORT` | SMTP port (`587`) |
| `SMTP_USERNAME` | Configured demo Gmail sender |
| `SMTP_PASSWORD` | Gmail App Password for the sender (required, never committed) |
| `SMTP_FROM` | Configured demo Gmail sender |
| `SMTP_AUTH` | SMTP authentication (`true`) |
| `SMTP_STARTTLS` | STARTTLS (`true`) |

Gmail SMTP uses STARTTLS. The Windows launcher prompts for the App Password if
`SMTP_PASSWORD` is not set and clears the other inherited SMTP overrides before starting.

On Windows, run `./start-with-gmail.ps1` from PowerShell in the `backend`
folder. It prompts for the local MySQL password and the Gmail App Password; both inputs are hidden.
The local JWT signing key is saved
outside the repository under `%LOCALAPPDATA%` and reused on later launches.
The launcher selects the bundled Java 21 runtime automatically.

The OTP endpoints are public. Newly registered customers are marked email
verified only after the code is accepted; admin-provisioned staff accounts are
marked verified. Existing database accounts with no value in the
`USR_EMAIL_VERIFIED` column remain usable.

## 1b. Configure `JWT_SECRET` (required)

`JWT_SECRET` is the key used to sign login tokens. It is **separate from**
`INITIAL_ADMIN_PASSWORD` — don't reuse the admin password here.

It can be either:
- a Base64 string that decodes to at least 32 bytes
  (e.g. `openssl rand -base64 32`), used as the raw key, or
- any plain-text passphrase, which is hashed with SHA-256 into a 256-bit key.

If it's missing or blank, startup fails with a message naming `JWT_SECRET`.
Use a long random value anywhere outside local development.

```bash
export JWT_SECRET="$(openssl rand -base64 32)"        # macOS/Linux
$env:JWT_SECRET = "a-long-random-passphrase"           # Windows PowerShell
```

## 2. Configure `INITIAL_ADMIN_PASSWORD`

The very first `ADMIN` account is created automatically the first time the
app starts, **if no `ADMIN` exists yet**, using the password in the
`INITIAL_ADMIN_PASSWORD` environment variable. It is never hard-coded, never
logged, and always BCrypt-hashed before storage.

Optional companion variables (both have safe defaults):

| Variable                | Default             |
|--------------------------|--------------------|
| `INITIAL_ADMIN_USERNAME` | `admin`            |
| `INITIAL_ADMIN_EMAIL`    | `admin@bank.local` |
| `INITIAL_ADMIN_PASSWORD` | *(none — required to bootstrap)* |

**If `INITIAL_ADMIN_PASSWORD` is not set**, the app still starts normally —
it just skips creating the admin and logs a warning. Set the variable and
restart whenever you're ready.

### Setting it in Eclipse (Windows or any OS)

1. Right-click the project → **Run As → Run Configurations…**
2. Select your Spring Boot run configuration (or create one for
   `DemoApplication`).
3. Go to the **Environment** tab → **New…**
4. Add:
   - Name: `INITIAL_ADMIN_PASSWORD`
   - Value: a strong password of your choosing (this is **not** committed
     anywhere — pick your own)
5. (Optional) Add `INITIAL_ADMIN_USERNAME` / `INITIAL_ADMIN_EMAIL` the same
   way if you don't want the defaults.
6. Click **Apply**, then **Run**.

### Setting it from a terminal (Windows / macOS / Linux)

```powershell
# Windows PowerShell (current session only)
$env:INITIAL_ADMIN_PASSWORD = "YourStrongPasswordHere"
.\mvnw.cmd spring-boot:run
```

```bash
# macOS / Linux
export INITIAL_ADMIN_PASSWORD="YourStrongPasswordHere"
./mvnw spring-boot:run
```

**Never commit a real password into `application.properties` or source
control** — it should only ever exist as an environment variable on your
own machine.

## 3. How the initial ADMIN is created

On every startup, `AdminInitializer` checks `AUTH_USERS` for an existing
`ADMIN`:

- **None exists** → creates exactly one, using `INITIAL_ADMIN_PASSWORD`
  (BCrypt-hashed), with `role = ADMIN`, `status = ACTIVE`.
- **One already exists** → does nothing. Restarting the app repeatedly
  never creates duplicates.
- **None exists AND the password isn't set** → skips bootstrap, logs a
  warning, app still starts.

There is no public API to create the first admin — this startup check is
the only path.

## 4. Start the application

```bash
./mvnw spring-boot:run
```

The app comes up on `http://localhost:8080`.

## 5. Log in as the initial ADMIN

```bash
curl -X POST http://localhost:8080/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"username":"admin","password":"YourStrongPasswordHere"}'
```

Response:

```json
{
  "token": "eyJhbGciOiJIUzI1NiJ9...",
  "tokenType": "Bearer",
  "expiresIn": 36000,
  "role": "ADMIN"
}
```

## 6. Copy the JWT

Copy the `token` value from the response above (without quotes) — you'll
use it as a Bearer token on every request to `/api/auth/users`.

## 7. Call `POST /api/auth/users` with the token

```bash
curl -X POST http://localhost:8080/api/auth/users \
  -H "Authorization: Bearer <paste-token-here>" \
  -H "Content-Type: application/json" \
  -d '{"username":"officer01","email":"officer@bank.com","password":"Bank@123456","role":"BANK_OFFICER"}'
```

## 8. Create a BANK_OFFICER

Same call as above with `"role":"BANK_OFFICER"`. Requires a valid ADMIN
token; any other role gets `403 Forbidden`.

## 9. Create another ADMIN

Same endpoint, `"role":"ADMIN"` in the body instead.

## 10. How customers register

Public, no token needed:

```bash
curl -X POST http://localhost:8080/api/auth/register \
  -H "Content-Type: application/json" \
  -d '{"username":"jane_doe","email":"jane@example.com","phone":"9876543210","password":"Password123!"}'
```

Always created with `role: CUSTOMER` — this cannot be overridden by the
client.

## 11. How each role logs in

All roles use the same endpoint — `POST /api/auth/login` with
`username`/`password`. The JWT returned contains whichever role is stored on
that account (`CUSTOMER`, `BANK_OFFICER`, or `ADMIN`). Three failed attempts
lock that username for three minutes. KYC email and mobile must match the email
and phone used at registration.

## 12. Testing the protected endpoint in Postman

1. **POST** `http://localhost:8080/api/auth/login` → Body → raw → JSON →
   `{"username":"admin","password":"..."}` → Send.
2. Copy `token` from the response.
3. New request: **POST** `http://localhost:8080/api/auth/users`.
4. **Authorization** tab → Type: **Bearer Token** → paste the token.
5. **Body** → raw → JSON → e.g.
   `{"username":"officer01","email":"officer@bank.com","password":"Bank@123456","role":"BANK_OFFICER"}`.
6. Send. Expect `201 Created`. Try the same request with no Authorization
   header (expect `401`), or with a customer's token (expect `403`).

## Running the tests

```bash
./mvnw test
```

Uses H2 in-memory (see `application-test.properties`) — no MySQL or
`INITIAL_ADMIN_PASSWORD` needed to run the test suite.


---

## Customer module (added)

Everything up to "customer is registered, verified and viewable by staff" is implemented.

### Flow

1. The customer requests and verifies an email OTP inline on the registration page. `POST /api/auth/register` then creates the CUSTOMER login using the short-lived verification token.
2. `GET /api/customer/profile` returns 404 `PROFILE_NOT_FOUND` until a profile exists, and the UI shows the onboarding wizard.
3. `POST /api/customer/profile` (**new**, see `docs/cust_auth_swagger_api.yaml`) saves personal data, names, address, contacts and one KYC document in one transaction. Status is `PENDING`, category `REGULAR`.
4. A BANK_OFFICER opens the customer, reviews the documents (optionally revealing the masked values; this is logged), sets the category and activates (`PUT /api/customer/{custId}` with `status=ACTIVE`). Activation requires at least one proof of ID.
5. **Officer creates the customer first (walk-in).** The officer creates the customer (`POST /api/customer`) and gives them the customer ID. When the customer later registers online, the onboarding page offers "The bank gave me a customer ID". `POST /api/customer/profile/link` attaches their login to that **same** record (same `CUST_ID`) after they prove who they are: customer id + date of birth + a mobile/email/ID number already on file. Wrong details give one generic error and 5 failures lock linking for 15 minutes. A profile already linked to a login cannot be claimed again, and creating a second customer with the same name and date of birth is rejected (409 `POSSIBLE_DUPLICATE`).
6. Only an ADMIN can delete (logical delete). Only an ADMIN creates BANK_OFFICER/ADMIN logins and manages classification values.

### Who can do what

| Endpoint | CUSTOMER | BANK_OFFICER | ADMIN |
|---|---|---|---|
| `GET/POST /api/customer/profile`, `POST /api/customer/profile/link` | own only | no | no |
| `GET /api/customer`, `GET /api/customer/{id}`, `POST`, `PUT` | no | yes | yes |
| `DELETE /api/customer/{id}` | no | no | yes |
| addresses, contacts (`/{custId}/addresses`, `/contacts`) | own only | any | any |
| names, proof-of-id: read | own only | any | any |
| names, proof-of-id: write | no | yes | yes |
| identification (all) | no | yes | yes |
| `GET /api/classification`, `/api/customer-category`, `/api/auth/me` | yes | yes | yes |
| classification write | no | no | yes |

Three layers enforce it: URL rules in `SecurityConfig`, `@PreAuthorize` on each controller method, and row-level ownership in `CustomerAccessService` (a CUSTOMER's customer id is always derived from their JWT; probing other or unknown ids returns 403 so ids cannot be enumerated).

### Customer ids

`CUST00000001`, `CUST00000002`, ... Each new customer inserts a row into `CUSTOMER_ID_SEQ` and the database's auto-increment value becomes the number, so concurrent onboardings and several app instances never collide. A rolled-back onboarding leaves a gap in the numbering; that is normal.

### Insert-only and the CUSTOMER_DETAILS key

* `CUSTOMER_DETAILS` has `CUST_ID` as its primary key, exactly as in the ER diagram. It holds the current state, and every other module references it by `CUST_ID` only (never the user id). Use `CustomerService.resolveCustId(username)` and `resolveCategoryCode(username)`.
* A single-column primary key allows only one row per customer, so the header row itself is changed in place. To keep the history insert-only, every create, update and delete also **inserts** a snapshot row into `CUSTOMER_DETAILS_HIST` (new table, never modified). A delete is logical: the row stays with `CUST_CRUD_VAL = 'D'`.
* All child tables (names, addresses, contacts, proof of ID, identification, classification) are strictly insert-only: a change inserts a new row, the highest id per classification is in force, and a delete inserts a tombstone (`*_CRUD_VAL = 'D'`).
* Audit columns (`*_USR_ID`, `*_LOCAL_TS`, `*_UUID`, `*_CRUD_VAL`, ...) are stamped on every insert.

### PII masking

ID numbers are masked (`********9012`) in every response unless a BANK_OFFICER/ADMIN passes `?unmask=true` (written to the log). A customer sees their own contact values, staff see them masked unless they unmask.

### Reference data

`DataSeeder` seeds classification values and `CUSTOMER_CATEGORY` (REGULAR, SENIOR_CITIZEN +1.0, EMPLOYEE +0.5, PREMIUM_USER +1.0) on first start. The category table is owned by the Product & Pricing group; adjust the values with them.

### Security fixes made

* `application.properties` had the database password committed in plain text. It now reads `DB_USERNAME` / `DB_PASSWORD` as the README already described. **Rotate that password.**
* `application-test.properties` now has a test-only `jwt.secret` so the suite runs without `JWT_SECRET`.
* CORS for the Angular dev server (`app.cors.allowed-origins`, default `http://localhost:4200`).

### Tests

`CustomerModuleSecurityIntegrationTest` covers the role matrix, ownership isolation, onboarding, masking, activation rules and insert-only history.

## Proof-of-ID rules and bulk generation (Fintech Lab)

* **Expiry:** every proof-of-ID has a start and end date. An omitted `endDate` means the ID never
  expires and is stored as the maximum date, `9999-12-31`. `endDate` before `startDate` is rejected (400).
* **Uniqueness:** an ID type + value (and an identification type + item) may be held by only one customer
  at a time. For proof of ID, another customer's current row clashes only if its validity period overlaps
  the new one. A clash returns 409 `DUPLICATE_PROOF_OF_ID` (or `DUPLICATE_IDENTIFICATION`). Spaces and
  hyphens are ignored when comparing values.
* **Bulk generation (Lab 9, CO5):** `POST /api/customer/bulk-generate?count=N` (ADMIN, 1 to 5000) creates N
  synthetic ACTIVE customers with names, address, contacts, Aadhaar and PAN, through the normal services.
  Each customer commits separately; the response reports created / failed counts and the first and last
  CUST_ID. Existing databases should run this once (optional hygiene; the app already treats a missing end date as no expiry):
  `UPDATE CUSTOMER_PROOF_OF_ID SET CPOI_END_DT = '9999-12-31' WHERE CPOI_END_DT IS NULL;`

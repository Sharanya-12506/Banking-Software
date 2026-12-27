# Banking Technology Lab: Login, Auth and Customer module (Group 10)

```
backend/    Spring Boot 4 + MySQL: auth (existing) + customer module (new)
frontend/   Angular 21 UI: register, login, onboarding, customer profile, officer and admin screens
```

## Run it

**1. Database and backend**

```
# MySQL running locally with an empty schema named in backend/src/main/resources/application.properties
export DB_USERNAME=root DB_PASSWORD=...        # never commit these
export JWT_SECRET='a-long-random-string-at-least-32-chars'
export INITIAL_ADMIN_PASSWORD='ChooseOne123!'  # seeds the first ADMIN (see backend/README.md)
cd backend && ./mvnw spring-boot:run           # http://localhost:8080
```

**2. Frontend**

```
cd frontend && npm install && npm start        # http://localhost:4200, proxies /api to :8080
```

Sign in as the seeded admin to create a BANK_OFFICER (Staff users), then register a customer in another browser profile and try the full flow.

## Production / Azure

`npm run build` produces `frontend/dist/frontend/browser`. Either host it as a static site that reverse-proxies `/api` to the backend, or copy it into `backend/src/main/resources/static` (you would then need a small SPA-fallback controller) and set `CORS_ALLOWED_ORIGINS` for any other origin.

## Notes for the other two groups

* Reference customers by **CUST_ID** only. Resolve the logged-in user with `CustomerService.resolveCustId(username)`.
* The rate add-on comes from `CUSTOMER_CATEGORY.CUST_CATEGORY_RATE_ADJ` via `resolveCategoryCode(username)`.
* Only customers with status `ACTIVE` should be allowed to open an FD.
* Add `permitAll` rules in `SecurityConfig` for the public product list / calculator endpoints, otherwise `anyRequest().authenticated()` blocks them for visitors.

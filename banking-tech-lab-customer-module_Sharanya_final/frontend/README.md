# Frontend

Angular 21 (standalone components, signals). `npm install && npm start` serves on http://localhost:4200 and proxies `/api` to http://localhost:8080 (`proxy.conf.json`).

Session token is kept in `sessionStorage`; screens are hidden by role (`core/guards.ts`), but the backend enforces every rule independently.

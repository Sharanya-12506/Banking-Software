# Builds the Angular portal and serves it with nginx, which also routes API paths to the backends.
# The build context is the portal folder (banking-tech-lab-customer-module_Sharanya_final/frontend).
FROM node:24-alpine AS build
WORKDIR /src
COPY package.json package-lock.json ./
RUN npm install --no-audit --no-fund
COPY . .
RUN npx ng build

FROM nginx:1.27-alpine
COPY --from=build /src/dist/frontend/browser /usr/share/nginx/html

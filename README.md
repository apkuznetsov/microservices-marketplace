# microservices-marketplace

[Русская версия](README-ru.md)

![Java](https://img.shields.io/badge/Java-17-orange)
![CI](https://github.com/apkuznetsov/microservices-marketplace/actions/workflows/ci.yml/badge.svg)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.2.1-green)
![Kotlin](https://img.shields.io/badge/Kotlin-2.1-blueviolet)
![Keycloak](https://img.shields.io/badge/Keycloak-26-red)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-17-3367ab)
![Liquibase](https://img.shields.io/badge/Liquibase-database--versioning-4477A5)
![Docker Compose](https://img.shields.io/badge/Docker--Compose-ready-2496ED)
![License](https://img.shields.io/badge/License-Apache_2.0-blue)

A small marketplace backend made up of independent Spring Boot services, plus a reusable settings library (Spring Boot starter). The HTTP APIs are secured with JWTs issued by Keycloak.

| Module | Port | What it does |
|---|---|---|
| `marketplace-core` | 8080 | Main REST API: categories, products, preorders, customers/sellers; Liquibase-managed PostgreSQL schema; springdoc OpenAPI UI |
| `marketplace-cashback` | 8081 | Card cashback service (accrue/pay/history) using Quartz plus a monthly scheduled job |
| `marketplace-chats` | 8082 | Group chat over WebSocket/STOMP with a static JS client |
| `marketplace-settings-starter` | — | Library: key-value settings persisted in its own table; auto-configured when added to a service |

Stack: Java 17, Spring Boot 4.2.1, Spring Security (OAuth2 Resource Server), Spring Data JPA, Liquibase, PostgreSQL 17, Keycloak 26, springdoc-openapi, with Kotlin 2.1 for the chat module.

![Chat UI](about/chat-general.png)

## Architecture

```mermaid
flowchart LR
  U[Browser / curl]
  subgraph auth [Keycloak :9990 — realm marketplace]
    R[roles: CUSTOMER · SELLER · MODERATOR]
  end
  CORE[marketplace-core :8080<br/>REST + springdoc + settings-starter]
  CB[marketplace-cashback :8081<br/>REST + Quartz scheduler]
  CHAT[marketplace-chats :8082<br/>WebSocket/STOMP, in-memory rooms]
  DB[(PostgreSQL :5432<br/>marketplace_db · marketplace_cashback · keycloak)]
  MH[MailHog :1025 / UI :8025]

  U -- Bearer JWT --> CORE
  U -- STOMP over SockJS --> CHAT
  U -- REST --> CB
  CORE -- verify iss / JWKS --> auth
  CORE -- Admin API: create user, send VERIFY_EMAIL --> auth
  auth -- verification email --> MH
  CORE --> DB
  CB --> DB
  auth --> DB
```

Customer sign-up flow:

```mermaid
sequenceDiagram
  participant C as Client
  participant A as marketplace-core
  participant K as Keycloak
  C->>A: POST /api/v1/customers {email, password}
  A->>K: Admin API: create user, role CUSTOMER, required action VERIFY_EMAIL
  K-->>C: email with action link (dev: MailHog)
  C->>K: click the link, complete verification (browser)
  C->>K: obtain a token (password grant)
  C->>A: PUT /api/v1/customers/{id} with JWT
```

Core domain (tables created by the Liquibase baseline):

```mermaid
erDiagram
  user_auth ||--o| customer : "c_user_id"
  user_auth ||--o| seller : "s_user_id"
  product_category ||--o{ product : "p_category_id"
  seller ||--o{ product : "p_seller_id"
  preorder |o--o| product : "p_preorder_id"
  preorder ||--o{ preorder_participation : "pp_preorder_id"
  customer ||--o{ preorder_participation : "pp_customer_id"
  product ||--o{ product_image_url : "piu_product_id"
```

## API map

| Service | Method & path | Access |
|---|---|---|
| core | `GET /api/v1/categories`, `/api/v1/categories/{id}`, `/api/v1/categories/{id}/products` | public |
| core | `POST/PUT /api/v1/categories[/{id}]` | role MODERATOR |
| core | `GET /api/v1/products/{id}` | public |
| core | `POST/PUT /api/v1/products[/{id}]` | role SELLER (owner-checked by id) |
| core | `POST /api/v1/customers` | public — creates a user identity in Keycloak |
| core | `GET /api/v1/customers/{id}`, `GET /api/v1/sellers/{id}`, `/api/v1/settings` | any valid JWT |
| core | `PUT /api/v1/customers/{id}` | role CUSTOMER |
| core | `POST/PUT /api/v1/sellers[/{id}]` | role SELLER |
| core | `/api/v1/preorders` (create/list/participations) | any valid JWT |
| core | `GET /v3/api-docs`, Swagger UI `/swagger-ui`, `/actuator/health` | public |
| cashback | `POST /api/cashback/accrue`, `POST /api/cashback/pay/{cardId}`, `GET /api/cashback/balance/{cardId}`, `GET /api/cashback/history/{cardId}` | no authentication |
| chats | STOMP: send `/app/chat.addUser`, `/app/chat.message`; subscribe `/topic/general`; endpoint `/ws` | open |

## Quickstart

Requirements: JDK 17+, Docker (Compose v2). Maven is provided through the bundled `./mvnw` wrapper.

```bash
cp .env.example .env
docker compose up -d postgres

# app databases + a dedicated Keycloak database (must exist before Keycloak starts;
# the Postgres password is only applied when the data volume is first initialized)
docker compose exec -T postgres psql -U admin -d postgres \
  -c "CREATE DATABASE marketplace_db" \
  -c "CREATE DATABASE marketplace_cashback" \
  -c "CREATE DATABASE keycloak"
docker compose up -d

./mvnw -q clean install -DskipTests

# run the main service with local development values (application-dev.yml)
SPRING_PROFILES_ACTIVE=dev ./mvnw spring-boot:run -f marketplace-core/pom.xml
```

Open `http://localhost:8080/swagger-ui/index.html`. End-to-end checks (registration, roles, catalog) are scripted:

```bash
bash scripts/smoke.sh   # 18 assertions against the running stack
```

To run the applications themselves in containers instead of on the host:

```bash
docker compose --profile app up -d --build
```

## Example session

Get a token for the pre-imported moderator user (realm `marketplace`, client `marketplace-core-client`):

```bash
TOKEN=$(curl -s -X POST http://localhost:9990/realms/marketplace/protocol/openid-connect/token \
  -d 'grant_type=password&client_id=marketplace-core-client&client_secret=marketplace-core-secret&username=moderator@marketplace.dev&password=modpass123' \
  | python3 -c "import json,sys;print(json.load(sys.stdin)['access_token'])")
```

Public endpoints need no token (`GET /api/v1/categories`, `GET /api/v1/products/{id}`, `POST /api/v1/customers` — the last one creates a user identity in Keycloak via the Admin API and sends a verification email; MailHog UI: `http://localhost:8025`). Everything else requires a JWT; access is enforced by realm roles:

```bash
curl -s -X POST http://localhost:8080/api/v1/categories \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"name":"Books","coverUrl":"https://example.com/cover.png"}'   # 201 as MODERATOR, 403 as CUSTOMER
```

Demo users (from `keycloak/realm-export.json`): `smoke@marketplace.dev/smokepass123` (CUSTOMER), `seller@marketplace.dev/sellerpass123` (SELLER), `moderator@marketplace.dev/modpass123` (MODERATOR).

## Project structure

```
.
├── marketplace-core/              # main REST API (:8080)
│   └── src/main/resources/db.changelog/   # Liquibase baseline: domain + settings tables
├── marketplace-cashback/          # cashback service (:8081)
├── marketplace-chats/             # WebSocket chat (:8082, Kotlin)
├── marketplace-settings-starter/  # settings library used by core
├── keycloak/realm-export.json     # realm, roles, clients, demo users (auto-imported)
├── scripts/smoke.sh               # e2e smoke over the live stack
├── .github/workflows/ci.yml       # GitHub Actions: build + tests + smoke job
├── docker-compose.yml             # postgres, keycloak, mailhog (+ apps under --profile app)
└── .env.example                   # local development values
```

Configuration: the base `application.yml` files reference `${ENV}` variables without defaults; local development values live in each module's `application-dev.yml` (`SPRING_PROFILES_ACTIVE=dev`), and container values come from Compose. A CI workflow is provided in `.github/workflows/ci.yml` (build, cashback tests, full smoke run).

# microservices-marketplace

[English version](README.md)

![Java](https://img.shields.io/badge/Java-17-orange)
![CI](https://github.com/apkuznetsov/microservices-marketplace/actions/workflows/ci.yml/badge.svg)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.2.1-green)
![Kotlin](https://img.shields.io/badge/Kotlin-2.1-blueviolet)
![Keycloak](https://img.shields.io/badge/Keycloak-26-red)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-17-3367ab)
![Liquibase](https://img.shields.io/badge/Liquibase-database--versioning-4477A5)
![Docker Compose](https://img.shields.io/badge/Docker--Compose-ready-2496ED)
![Лицензия](https://img.shields.io/badge/License-Apache_2.0-blue)

Maven-агрегатор микросервисов маркетплейса: `marketplace-core`, `marketplace-cashback`, `marketplace-chats`, общая библиотека `marketplace-settings-starter`. Аутентификация HTTP API — по JWT от Keycloak (OAuth2 Resource Server).

![Чат](about/chat-general.png)

## Требования

- JDK 17+ (сборка проверена на OpenJDK 26)
- Maven — через обёртку `./mvnw` (включена в репозиторий)
- Docker + Docker Compose (PostgreSQL 17, Keycloak 26)

## Сборка и тесты

```bash
# полная сборка reactor из корня (4 модуля); install — чтобы spring-boot:run и контейнерные
# сборки видели marketplace-settings-starter в ~/.m2 (простого package недостаточно):
./mvnw -q clean install -DskipTests

# после изменения marketplace-settings-starter — обязательно пересобирать с clean install,
# иначе core подтянет старый jar из ~/.m2 со «старыми» классами:
./mvnw -q clean install -f marketplace-settings-starter/pom.xml

# интеграционные тесты cashback (нужен поднятый PostgreSQL и база marketplace_cashback
# с учётными данными из application-dev.yml: admin/12345 — см. .env):
docker compose up -d postgres
cp .env.example .env   # значения по умолчанию совпадают с dev-профилем
docker compose exec -T postgres pg_isready -U admin
docker compose exec -T postgres psql -U admin -d postgres -c "CREATE DATABASE marketplace_cashback"
./mvnw test -f marketplace-cashback/pom.xml
```

## Локальный запуск

1. Инфраструктура (PostgreSQL `:5432`, Keycloak HTTP `:9990`, MailHog SMTP `:1025` / UI `:8025`; realm `marketplace` импортируется автоматически из `keycloak/realm-export.json`).
   Важно: пароль PostgreSQL из `.env` применяется только при первой инициализации тома — если значение изменилось после подъёма БД, пересоздайте volume или выполните `ALTER USER`.

   Сначала создайте базы — иначе Keycloak упадёт на старте (у него своя БД `keycloak`); повторный `docker compose up -d` уже запустит его:
   ```bash
   cp .env.example .env
   docker compose up -d postgres
   docker compose exec -T postgres psql -U admin -d postgres \
     -c "CREATE DATABASE marketplace_db" -c "CREATE DATABASE marketplace_cashback" -c "CREATE DATABASE keycloak"
   docker compose up -d
   ```
2. Запуск сервисов с профилем `dev` (значения секретов для разработки лежат в `application-dev.yml`, в базовых конфигах — только `${ENV}`; сборка — по модулям через `-f`):
   ```bash
   SPRING_PROFILES_ACTIVE=dev ./mvnw spring-boot:run -f marketplace-core/pom.xml      # :8080
   SPRING_PROFILES_ACTIVE=dev ./mvnw spring-boot:run -f marketplace-cashback/pom.xml   # :8081
   ./mvnw spring-boot:run -f marketplace-chats/pom.xml                                 # :8082 (WebSocket-чат)
   ```

## Демо-пользователи Keycloak (realm `marketplace`)

| Логин | Пароль | Роль |
|---|---|---|
| `smoke@marketplace.dev` | `smokepass123` | CUSTOMER |
| `seller@marketplace.dev` | `sellerpass123` | SELLER |
| `moderator@marketplace.dev` | `modpass123` | MODERATOR |

Получение токена (password grant, клиент `marketplace-core-client`):

```bash
curl -s -X POST http://localhost:9990/realms/marketplace/protocol/openid-connect/token \
  -d 'grant_type=password&client_id=marketplace-core-client&client_secret=marketplace-core-secret&username=moderator@marketplace.dev&password=modpass123'
```

## Архитектура

```mermaid
flowchart LR
  U[Браузер / curl]
  subgraph auth [Keycloak :9990 — realm marketplace]
    R[роли: CUSTOMER · SELLER · MODERATOR]
  end
  CORE[marketplace-core :8080<br/>REST + springdoc + settings-starter]
  CB[marketplace-cashback :8081<br/>REST + Quartz]
  CHAT[marketplace-chats :8082<br/>WebSocket/STOMP, комнаты в памяти]
  DB[(PostgreSQL :5432<br/>marketplace_db · marketplace_cashback · keycloak)]
  MH[MailHog :1025 / UI :8025]

  U -- Bearer JWT --> CORE
  U -- STOMP over SockJS --> CHAT
  U -- REST --> CB
  CORE -- проверка iss / JWKS --> auth
  CORE -- Admin API: создание пользователя, VERIFY_EMAIL --> auth
  auth -- письмо со ссылкой --> MH
  CORE --> DB
  CB --> DB
  auth --> DB
```

Регистрация покупателя:

```mermaid
sequenceDiagram
  participant C as Клиент
  participant A as marketplace-core
  participant K as Keycloak
  C->>A: POST /api/v1/customers {email, password}
  A->>K: Admin API: пользователь, роль CUSTOMER, действие VERIFY_EMAIL
  K-->>C: письмо со ссылкой (dev: MailHog)
  C->>K: клик по ссылке, подтверждение email
  C->>K: токен (password grant)
  C->>A: PUT /api/v1/customers/{id} с JWT
```

Домен core (создаётся базовыми миграциями Liquibase — baseline):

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

## Карта API

| Сервис | Метод и путь | Доступ |
|---|---|---|
| core | `GET /api/v1/categories`, `/api/v1/categories/{id}`, `/api/v1/categories/{id}/products` | публично |
| core | `POST/PUT /api/v1/categories[/{id}]` | роль MODERATOR |
| core | `GET /api/v1/products/{id}` | публично |
| core | `POST/PUT /api/v1/products[/{id}]` | роль SELLER (+ проверка владельца по id) |
| core | `POST /api/v1/customers` | публично — создаёт учётную запись в Keycloak |
| core | `GET /api/v1/customers/{id}`, `GET /api/v1/sellers/{id}`, `/api/v1/settings` | любой валидный JWT |
| core | `PUT /api/v1/customers/{id}` | роль CUSTOMER |
| core | `POST/PUT /api/v1/sellers[/{id}]` | роль SELLER |
| core | `/api/v1/preorders` (создание, списки, участия) | любой валидный JWT |
| core | `GET /v3/api-docs`, Swagger UI `/swagger-ui`, `/actuator/health` | публично |
| cashback | `POST /api/cashback/accrue`, `POST /api/cashback/pay/{cardId}`, `GET /api/cashback/balance/{cardId}`, `GET /api/cashback/history/{cardId}` | без аутентификации |
| chats | STOMP: `/app/chat.addUser`, `/app/chat.message`; подписка `/topic/general`; сокет `/ws` | без аутентификации |

## Смоук e2e

После развёртывания стенда и запуска core (любым способом):

```bash
./scripts/smoke.sh        # 18 проверок: публичные маршруты, регистрация→письмо→логин→профиль,
                          # роли (403), продавец→товар→imageUrls; переменные KC_URL/CORE_URL/MAILHOG_URL
```

## Контейнеризация приложений

Все три сервиса собраны в образы (`eclipse-temurin:17-jre`, jar из `target/`) и вынесены в профиль `app`:

```bash
./mvnw -q clean install -DskipTests        # контейнеру starter из ~/.m2 не нужен, но сборка — по модулям
docker compose --profile app up -d --build # core :8080, cashback :8081, chats :8082 + инфраструктура
bash scripts/smoke.sh
```

В контейнерном режиме БД/Keycloak/MailHog доступны по именам сервисов; для core заданы
`KEYCLOAK_ISSUER_URI` (валидация `iss` — адрес с хоста) и `KEYCLOAK_JWK_SET_URI`
(получение ключей по внутренней сети), поэтому JWT-проверка работает из контейнера.

- Секретов в репозитории нет: базовые `application.yml` используют только переменные окружения (см. `.env.example`), dev-значения изолированы в `application-dev.yml`.
- Схема БД core применяется при старте через Liquibase (`marketplace-core/src/main/resources/db.changelog`), таблица стартера `ss_setting` — его собственным changelog-файлом.
- Собственный JWT/OTP/activation-код (jjwt) удалён; аутентификация и регистрация покупателей идут через Keycloak (Admin API), проект на Spring Boot 4.2.x.

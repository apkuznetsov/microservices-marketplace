# Отчёт по прогонам — microservices-marketplace

Итоговый свод всех проверок, выполненных в сессиях 2026-12-22 (раунды 1–10; детальная летопись — в `report.md`). Стенд на момент отчёта: всё в Docker (`core`, `cashback`, `chats`, `postgres` healthy, `keycloak`, `mailhog`), рабочее дерево: 195 изменённых/новых файлов (+506/−5651), коммиты не создавались.

## 1. Типы прогонов и их результат (финальное состояние)

| Прогон | Команда | Среда | Результат |
|---|---|---|---|
| Полная сборка reactor | `./mvnw clean install -DskipTests` | macOS/arm64, JDK 26 (цели — release 17) | SUCCESS, 4/4 модуля (starter, core, cashback, chats) |
| Сборка в контейнерах | образы `eclipse-temurin:17-jre` из jar'ов | Docker | собраны и запущены все 3 приложения |
| Интеграционные тесты cashback | `./mvnw test -f marketplace-cashback/pom.xml` | реальный Postgres, профиль dev | **Tests run: 2, Failures: 0, Errors: 0** (повторено на Boot 3.4 и Boot 4.2.1) |
| E2E-смоук API | `bash scripts/smoke.sh` | хостовый запуск и контейнерный (Boot 3.4 и 4.2.1) | **18/18 passed, 0 failed** |
| Swagger/OpenAPI | `GET /v3/api-docs`, `/swagger-ui` | контейнерный core | openapi 3.0.1, 13 paths, UI 200 (springdoc 3.3.0) |
| WebSocket чата | `GET :8082/ws/info` | контейнерный chats | корректный SockJS-хендшейк, страница с SockJS 1.6.1 |
| Liquibase | старт core/cashback на чистой БД | Postgres 17.4 | baseline (0005) + 0006 (drop password) + changelog стартера применены; cashback-changelog поднимает свою схему под тесты |
| Keycloak-persist | `docker compose restart keycloak` | KC на Postgres | пользователи и realm сохранены |

## 2. Матрица проверок `scripts/smoke.sh` (18/18)

| Группа | Проверка | Ожидалось | Факт |
|---|---|---|---|
| инфраструктура | admin-токен (client_credentials) | получен | OK |
| public | `/actuator/health` | 200 | 200 |
| public | `GET /api/v1/categories?page=1` без токена | 200 | 200 |
| public | `GET /api/v1/products/{id}` без токена | 200/404 | OK |
| negative | `GET /api/v1/customers/1` без токена | 401 | 401 |
| negative | `GET /api/v1/categories?page=0` | 400 | 400 |
| customer | `POST /api/v1/customers` (создаёт юзера в Keycloak через Admin API) | 201 | 201 |
| customer | пользователь виден в KC | да | OK |
| customer | логин password-grant после верификации (emulation) | токен | OK |
| customer | `PUT` профиля под CUSTOMER | 200/404 | OK |
| negative | дубль-регистрация | 400 | 400 |
| roles | `POST /api/v1/categories` под MODERATOR | 201 | 201 |
| roles | `POST /api/v1/categories` под CUSTOMER | 403 | 403 |
| seller | юзер+роль SELLER в KC | 201/204 | OK |
| seller | логин продавца | токен | OK |
| seller | `POST /api/v1/sellers` | 201 | 201 |
| seller | `POST /api/v1/products` с 2 imageUrls | 201 + картинки в ответе | OK |
| seller | `GET /api/v1/products/{id}` без токена | картинка из БД | OK |

## 3. Ручные e2e-проверки сверх смоука (зафиксированы в report.md)

- **Почтовая цепочка**: `POST /customers` → письмо «Update Your Account» в MailHog с валидной action-token-ссылкой (QP-декод); финальный браузерный клик намеренно не автоматизирован (решение владельца), эквивалент — admin-API.
- **Статусы ошибок после фикса `getStatus()`**: отсутствующие сущности → 404 с корректным JSON-телом, валидация цены → 400, роль-нарушение → 403, аноним → 401.
- **Персистентность**: recreation KC не стирает runtime-пользователей (БД Postgres); замечено: `--import-realm` с OVERWRITE пересоздаёт realm из файла.

## 4. Блокеры, найденные прогонами и устранённые на месте (все — предсуществующие)

1. JDK 26 + Lombok 1.18.28/30: аннотационная обработка не запускалась → Lombok 1.18.48 + `annotationProcessorPaths`.
2. Legacy `SecurityContextHolder.MODE_INHERITABLETHREADLOCAL` → `@PreAuthorize` возвращал пустой 401 с валидным токеном.
3. `ServiceErrorCode`: Lombok `getHttpStatus()` vs интерфейсный `getStatus()` → все ошибки были 500.
4. Битый JPQL `= : email` в `SellerRepo`/`CustomerRepo` → падение всех seller/customer-flows.
5. `CustomerServiceImpl.updateCustomerById` терял связь с `user` → 500.
6. `SettingRepoStarter`: `Long` id при `@Id String code` + JPQL `ORDER BY s.id`.
7. `JwtFilter` (@Component) падал на парсинге RS256-токенов jjwt-HMAC.
8. Вложенные `\"` в `smoke.sh` ломались bash 3.2 → ложный FAIL дубль-регистрации.
9. Boot 4.2.1: переехавшие autoconfig-классы, удалённые starters — исправлено в раунде 10 (детали в report.md §17).

## 5. Clean-room прогон (раунд 11)

С нуля: `down -v`, без `.env`, изолированный Maven-кэш. Поймал и закрыл 4 проблемы (детали — `report.md` §18): отсутствующий на Boot 4 модуль `spring-boot-liquibase` (схемы не создавались), подавление core-liquibase стартерным bean'ом, остатки Spring Cloud в chats, дыры порядка/значений в README и `.env.example`. Финал: reactor 4/4, cashback 2/2, **smoke 18/18** на чистых БД и холодном кэше.

## 6. Что НЕ покрыто прогонами

- CI (`.github/workflows/ci.yml`) — не выполнялся ни разу: нужен push (ждёт команды владельца).
- Коммиты/пуш — рабочее дерево не закоммичено.
- Секреты в истории Git — ротация отложена до реального деплоя.
- Операции с предзаказами (`/api/v1/preorders`) — только компиляция и ручные проверки ранних раундов; в `smoke.sh` не включены.

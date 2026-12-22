# Отчёт по прогону рефакторинга — microservices-marketplace

Дата: 2026-12-22. Диапазон: план из `plan.md` — шаги 1–14 (аудит), затем решения интервью A–L, затем рантайм-верификация после запуска Docker. Правки внесены, автоматических изменений архитектуры из отложенного big-plan (Boot 4.2.1 / миграция на Keycloak-регистрацию) не делалось.

## 1. Окружение

| Компонент | Значение |
|---|---|
| ОС / shell | macOS (darwin), zsh |
| JDK | OpenJDK 26.0.1 (единственный доступный; JDK 17/21 в системе нет) |
| Сборка | Maven wrapper 3.9.2 (корневой), reactor-агрегатор |
| Инфраструктура | Docker Compose: postgres 17.4 (`:5432`), keycloak 26.0.6 (`:9990` HTTP, `:9991` HTTPS) |
| Базы данных | `marketplace_db`, `marketplace_cashback` (созданы на чистой инстанс-БД) |

## 2. Итоговые результаты сборки

| Модуль | Результат | Примечание |
|---|---|---|
| `marketplace-settings-starter` | SUCCESS | переименован полностью (A–G), `clean install` в `~/.m2` |
| `marketplace-core` | SUCCESS | собирается из корня и отдельно |
| `marketplace-cashback` | SUCCESS | `package` + тесты |
| `marketplace-chats` | SUCCESS | собрался впервые: Kotlin 1.7.22 → **2.1.21** (1.7.22 падал на JDK 26) |
| корневой `./mvnw -DskipTests package` | **BUILD SUCCESS (5/5)** | агрегатор починен: были несуществующие `marketplace-auth/configuration/gateway/backend` |

## 3. Функциональные тесты

`./mvnw test -f marketplace-cashback/pom.xml` против реального Postgres: **Tests run: 2, Failures: 0, Errors: 0** (`CashbackServiceTest.accrue_cashback`, `pay_cashback`). Профиль `dev` подключён через `@ActiveProfiles("dev")`, т.к. базовый `application.yml` теперь без дефолтов.

## 4. Смоук-матрикс marketplace-core (итоговая сборка)

| # | Сценарий | Ожидалось | Факт |
|---|---|---|---|
| 1 | `GET /api/v1/categories?page=1` без токена | 200 | 200 |
| 2 | `POST /api/v1/customers` без токена (регистрация) | 201 | 201 |
| 3 | `PUT /api/v1/customers/1` под токеном CUSTOMER | 200 | 200 (профиль сохранён: name/address/country/email) |
| 4 | `POST /api/v1/categories` под CUSTOMER (нужен MODERATOR) | 403 | 403 |
| 5 | `GET /api/v1/customers/1` под токеном | 200 | 200 |
| 6 | `GET /api/v1/customers/1` без токена | 401 | 401 |
| 7 | `GET /actuator/health` | UP | UP (db PostgreSQL UP) |
| 8 | `GET /api/v1/settings` (стартер под новым URL) | 200 | 200, `{"code":"greeting","value":"Hello, World!"}` |
| 9 | OpenAPI `/v3/api-docs`: старый `/settings-starter/v1/settings`, `/test`, `/debug` отсутствуют | — | подтверждено |

## 5. Смоук marketplace-chats

- Старт на JDK 26 с Kotlin 2.1.21 — OK (`:8082`).
- `GET /` — страница отдаётся, CDN: sockjs-client **1.6.1** (было 1.1.4), stomp.js 2.3.3 (актуальная на cdnjs).
- `GET /ws/info` — корректный SockJS-хендшейк.
- `main.js`: событие выхода приведено к `LEFT` (enum сервера).

## 6. Liquibase

| Changelog | Изменения | Результат |
|---|---|---|
| core `0005-create-domain-tables.xml` (новый) | `user_auth(email…)`, `customer`, `seller`, `product_category`, `preorder`, `product`, `product_image_url`, `preorder_participation`, `hibernate_sequence` | применён на чистой БД, 8 таблиц + sequence |
| core master | добавлен include changelog'а стартера до `0004-insert` (иначе INSERT в несуществующую `ss_setting`) | применён |
| starter | `ss_setting` создаётся стартером | OK |

## 7. Ключевые находки прогона (предсуществующие дефекты, всплывшие на смоуке — исправлены)

1. **Legacy `SecurityContextHolder.setStrategyName(MODE_INHERITABLETHREADLOCAL)`** (`InitializingBean` в `SecurityConfiguration`) — ломал method-security c JWT: все `@PreAuthorize`-маршруты отдавали пустой 401 даже с валидным токеном и нужной ролью. Удалён (класс-заменителя в SS6 не требуется).
2. **`CustomerServiceImpl.updateCustomerById`** заменял сущность целиком → терял `c_user_id` (NOT NULL) → 500. Переписан на точечное обновление.
3. **`JwtFilter` как `@Component`** регистрировался в servlet-цепочке и падал при парсинге Keycloak RS256 через jjwt-HMAC (`IllegalArgumentException: Key bytes can only be specified for HMAC…`). Снята `@Component`; сам класс — кандидат на удаление вместе с jjwt (big-plan).
4. **Старая версия стартера в `~/.m2`** маскировала переименование URL: потребовался `clean install` (без `clean` в jar оставались старые классы `Setting*Starter`).
5. **Ломаный корневой агрегатор** и **отсутствие baseline-миграций доменных таблиц** — исправлены (пункты 2 и 6).

## 8. Изменённые файлы (сводка рабочего дерева)

- `pom.xml`, `.gitignore`, `.env.example`, `docker-compose.yml`, `keycloak/realm-export.json`
- `marketplace-core`: `App.java`, `web/SecurityConfiguration.java`, `products/**` (сервисы/валидаторы/контроллеры/DTO), `users/domain/User.java`, `roles/**` (User/Product/Customer/Seller), `users/service/UserServiceImpl.java`, `pagination/PageUtils.java`, новые `pagination/PageUtils.java`, `products/service/UrlValidator.java`, `db.changelog/**`, `application.yml` + новый `application-dev.yml`, `pom.xml`
- `marketplace-cashback`: `dao/CashbackDao.java`, новый `exception/CashbackException.java`, `mapper/CashbackResponseMapper.java`, `application.yml` + новый `application-dev.yml`, тест с `@ActiveProfiles`, `pom.xml`
- `marketplace-chats`: `pom.xml` (Kotlin 2.1.21, artifactId), `ChatStompController.kt`, `static/js/main.js`, `static/index.html`, `application.yml` (новый), удалены `bootstrap*.yml`
- `marketplace-settings-starter`: переименованные классы/файлы, `SettingRepoStarter→SettingRepository` (`String` id), URL `/api/v1/settings`, `pom.xml`
- Удалено: `gists/`, `core/`, `marketplace-orders/`, `marketplace-kafka/`, `marketplace-dispatcher/`, `marketplace-config/`, `docker/`, HELP.md ×3, `TestController`, `DebugController`, `TestDataConfig`, `EmailingMessage`, `RestConfiguration`, `utils/UserContext*`

## 9. Раунд 3 (после отчёта) — остаток закрыт

- **Удалён мёртвый собственный auth-стек core**: `auth/*` (кроме `AuthProviderConfig` с PasswordEncoder, нужен локальной регистрации), `JwtFilter`, OTP/activation контроллеры-сервисы-DTO, `Otp`/`OtpRepo`, activation-listener и `CustomerPublisher*`; из POM убраны `jjwt` и `javax.servlet-api`; из yml — блоки `auth.*`/`activation`. Legacy-маршруты `/api/v1/auth/*`, `/api/v1/otp/*`, `/api/v1/activation/*` исчезли из OpenAPI (проверено).
- **Исправлен системный баг статусов ошибок**: `ServiceErrorCode.getStatus()` — default-метод (всегда 500), а Lombok из поля `httpStatus` генерирует `getHttpStatus()`; переопределение `getStatus()` добавлено во все 7 enum core. Теперь отсутствующий продавец/категория → 404, невалидная страница → 400 (проверено).
- **Realm расширен**: `seller@marketplace.dev/SELLER`, `moderator@marketplace.dev/MODERATOR` в `keycloak/realm-export.json` (+import подтверждён).
- **Матрица ролей на живом стенде**: MODERATOR `POST /api/v1/categories` → **201** (категория появляется в списке), CUSTOMER туда же → **403**, SELLER `PUT /api/v1/sellers/1` при отсутствии профиля → **404**, без токена → 401.
- **Регресс**: cashback `Tests run: 2, Failures: 0, Errors: 0`; сборка core чистая после всех удалений.
- **README переписан**: требования, команда сборки (с обязательным `clean install` стартера), локальный запуск через `.env`/dev-профиль, демо-пользователи Keycloak, получение токена, публичные/защищённые маршруты.

## 10. Раунд 4 — сквозная аутентификация через Keycloak (big-plan, санкционирован владельцем)

- **Регистрация покупателя переведена на Keycloak Admin API**: новый `keycloak/KeycloakAdminClient` (client_credentials-токен, создание юзера с ролью CUSTOMER + `VERIFY_EMAIL`, обработка 409→400, ошибки провайдера→503 `KEYCLOAK_REGISTRATION_FAILED`). Контракт `POST /api/v1/customers` не менялся; локальный хеш-пароль больше не хранится.
- **`user_auth.password` удалён** (changeset `0006-drop-user-password` + поле `User.password` + `AuthProviderConfig/PasswordEncoder`); `User` больше не реализует `UserDetails`; из `UserService` убраны `confirmEmail`/`doesUserPasswordMatch` (в т.ч. предсуществующий баг перепутанных аргументов `matches(raw, encoded)` — мёртвый код удалён вместе с методом).
- **Новый `POST /api/v1/sellers`** (`@SellerPermission`): локальный профиль продавца по email из JWT; `SELLER_ALREADY_EXISTS` (400).
- **Realm**: клиент `marketplace-core-admin` (service account + view-realm/view-users/query-users/manage-users), конфиг `keycloak.admin.*` (env в базе / значения в dev), `.env.example` дополнен.
- **Найден и исправлен ещё один системный предсуществующий баг**: в `SellerRepo.findByEmail` и `CustomerRepo.findByEmail` JPQL был бит — `= : email` (пробел в именованном параметре) → `No argument for named parameter` на всех flows с этими репозиториями (создание/обновление товара, предзаказы). Заодно убрано строковое сравнение enum-поля (`role = 'SELLER'`).
- **Выяснено (поведение KC 26, не баг)**: юзеры Admin API без `firstName/lastName` получают «Account is not fully set up» (требование профиля) — клиент теперь заполняет имя из локальной части email.

**E2E-цикл на живом стенде (после фикса репо-запросов):**
| Шаг | Результат |
|---|---|
| `POST /api/v1/customers` newd@ | 201, юзер+роль в Keycloak |
| эмуляция клика VERIFY_EMAIL (admin API) | 204 |
| password-grant логин newd@ | токен получен |
| `PUT /api/v1/customers/{id}` под CUSTOMER | 200 |
| повторная регистрация дубля | 400 `USER_ALREADY_EXISTS` |
| `POST /api/v1/sellers` под SELLER | 201 (id=1, email из JWT) |
| `POST /api/v1/products` под SELLER | 201 (商品 появился в публичных `GET /api/v1/products/1` и `GET /api/v1/categories/1/products` — 200) |
| валидатор цены | 400 `PRODUCT_PRICE_OUT_OF_RANGE` с корректным телом |

## 11. Остаток (актуальный)

- ProductMapper не возвращает `imageUrls` при POST/GET товара (видно в ответе шага H) — следующий маленький шаг.
- Реальный e-mail для `VERIFY_EMAIL` (mailhog в compose) и отказ от ручного подтверждения.
- Апгрейд Boot 3.4 → 4.2.x, отказ от RestTemplate-клиента в пользу Typed API — big-plan.
- Ротация секретов из истории Git.
- Локально запущены: core (:8080, dev), chats (:8082), postgres+keycloak.

## 12. Раунд 5 — imageUrls и почтовая цепочка VERIFY_EMAIL

- **`ProductMapper` возвращает `imageUrls`** (был хардкод `null`): картинки собираются из `product.getImageUrls()`. Проверено: `POST /api/v1/products` с 2 URL → в ответе обе; `GET /api/v1/products/{id}` (публично) → из БД.
- **MailHog в compose** (`:1025` SMTP, `:8025` UI) + `smtpServer{host:mailhog,port:1025,from:noreply@marketplace.dev}` в realm-export; dev-профиль core переключён на localhost:1025.
- **Цепочка подтверждения e-mail**: `KeycloakAdminClient` шлёт письмо через `PUT /users/{id}/execute-actions-email ["VERIFY_EMAIL"]` (query-флаг `sendVerificationEmail=true` на create в KC 26 писем не генерирует). Подтверждено: регистрация → 201, в MailHog письмо «Update Your Account» с action-token-ссылкой realm. Финальный клик — стандартный браузерный flow Keycloak (форма login → confirm), для автотеста эмулируется `emailVerified` через Admin API (как в раунде 4).
- **Важное наблюдение**: `--import-realm` c стратегией OVERWRITE_EXISTING при recreation контейнера пересоздаёт realm — пользовательские юзеры, созданные в рантайме, исчезают (демо-юзеры из export — нет). Для персистентности — volume для H2/внешняя БД KC или не пересоздавать контейнер.
- Регресс: сборка core зелёная; smoke: продавец `POST /api/v1/sellers` 201 → `POST /api/v1/products` 201 с imageUrls → публичные GET 200.

## 13. Раунд 6 — персистентность Keycloak

- **Keycloak переведён с эфемерного H2 на свою БД `keycloak` в том же compose-Postgres** (`KC_DB=postgres`, `depends_on postgres healthy`); убран устаревший `version: '2.1'`; README: команда создания трёх БД.
- **Проверено**: `docker compose restart keycloak` → runtime-пользователи сохранены (6 в `user_entity`), login `newh@` выдаёт токен, `PUT /api/v1/customers/{id}` → 200. Раньше recreation контейнера стирал всех несозданных-из-export юзеров (OVERWRITE_EXISTING-импорт пересоздавал realm).
- **Граница автоматизации**: страница VERIFY_EMAIL в Keycloak 26 (тема v2) рендерит форму логина через JS-модули — финальный «клик» из письма воспроизводится только headless-браузером; в CI/смоуке эквивалентно подтверждается админ-API (`PUT emailVerified`). Отправку письма и валидность ссылки автотест подтверждает (MailHog v2 API + QP-декод).

## 14. Раунд 7 — транзакционные границы и e2e-смоук в репозитории

- **`spring.jpa.open-in-view: false`** (core) — HTTP-поток больше не дёргает lazy-связи; вместо этого read-методы `ProductServiceImpl`/`PreorderServiceImpl` помечены `@Transactional(readOnly = true)` (атрибут `readOnly` — только у Spring-аннотации; `jakarta.transaction.Transactional` её не имеет — учтено fully-qualified).
- **`scripts/smoke.sh`** — весь прогнанный вручную e2e-матрикс оформлен исполняемым скриптом (public-маршруты, жизненный цикл покупателя с созданием/верификацией через Admin API, матрица ролей, продавец → товар → imageUrls; уникальные email по timestamp). Проходит **18/18** как с open-in-view, так и после его отключения.
- Регресс: cashback `Tests run: 2, Failures: 0, Errors: 0`, `BUILD SUCCESS`.

## 15. Раунд 8 — план раунда 8 из plan.md, шаги 1–8

- Шаги 1–2 (POM): `spring-kafka` и `spring-boot-starter-oauth2-client` в текущем POM отсутствовали уже после правок раундов 3–4 (проверено grep/diff); удалены оставшиеся мёртвые yml-секции `oauth2.client` (base + dev).
- Шаг 3: compose переведён на `KC_BOOTSTRAP_ADMIN_USERNAME/PASSWORD` (дестрейт-варнинг KC-SERVICES0110 исчез, лог чист, realm импортируется).
- Шаги 4–5: новый `.github/workflows/ci.yml` — job `backend` (JDK 17, postgres 17.4 service container, `clean install` + cashback-тесты) и job `smoke` (compose-стенд + запуск core + `scripts/smoke.sh`, лог приложения при падении). Первый фактический прогон — на push к GitHub (remote `apkuznetsov/microservices-marketplace`).
- Шаг 6: `KeycloakAdminClient` переписан с `RestTemplate` на `RestClient` (Spring 6.1, без новых зависимостей) + кэш admin-токена с запасом 30 с. Смоук-цикл регистрации проходит через нового клиента.
- Шаг 7: публичные маршруты вынесены в `security.public.get/post` (comma-separated — YAML-список через `@Value` не биндится, учтено), `SecurityConfiguration` читает свойства.
- Шаг 8: `.dockerignore` для трёх приложений; `docker compose config -q` — OK.
- Регресс: сборка core зелёная; **smoke 18/18**; cashback-тесты без ошибок.

## 16. Раунд 9 — контейнеризация приложений (пункт 9 плана)

- **Dockerfile'ы трёх сервисов** (`eclipse-temurin:17-jre` + jar из `target/`), `.dockerignore` скорректированы (target НЕ игнорируется — он нужен COPY); для core добавлен `KEYCLOAK_JWK_SET_URI` (валидация `iss` по хостовому адресу, получение ключей по внутренней сети) — yml с разумными дефолтами.
- **compose: сервисы `core`/`cashback`/`chats` под профилем `app`** — обычный `docker compose up` не меняется (инфраструктура), `--profile app` поднимает всё приложение с env из compose (БД/Keycloak/MailHog по именам сервисов).
- **Найдено по ходу**: cashback слушает 8081 только через `SERVER_PORT` env (в jar-конфиге порт по умолчанию 8080); реальный путь API — `/api/cashback/*` (аккуратная проверка без actuator: accrue/balance/pay отдают бизнес-ответ `Card not found` (400) корректной формой — БД+liquibase+`CashbackException`-хэндлер в контейнере работают).
- **Проверка**: `docker compose --profile app up -d --build` → весь стенд в контейнерах, `scripts/smoke.sh` — **18/18** (тот же скрипт, что для хостового запуска), WS-хендшейк чата 200.

## 17. Раунд 10 — миграция Spring Boot 4.2.1 (пункт 10 плана, пилот → полный перенос)

Пилот на cashback прошёл без правок кода (parent 3.4.0→4.2.1, springdoc 2.6→3.3.0; тесты 2/2) — после чего миграция каскадирована на все модули.

Список изменений миграции (каждое — следствие конкретной поломки Boot 4 / Spring 7 / Jackson 3):
- `marketplace-settings-starter`: parent→4.2.1; `JpaRepositoriesAutoConfiguration` переехал в `org.springframework.boot.data.jpa.autoconfigure.DataJpaRepositoriesAutoConfiguration` (правка `SettingAutoconfig`).
- `marketplace-chats`: parent 3.0.6→4.2.1; удалён мёртвый legacy `com.spotify:dockerfile-maven-plugin` (не работает на arm64, заменён Dockerfile+compose); `ChatStompController`: `message.content` стал nullable в SS7 → null-safe привязка username.
- `marketplace-core`: parent 3.4.4→4.2.1; springdoc→3.3.0; удалён `hibernate-enhance-maven-plugin` (под Hibernate 7 нет release-версии плагина; оптимизации lazy/dirty не влияют на корректность); снят `spring-boot-starter-aop` (в Boot 4 AOP встроен); добавлен `spring-boot-security-oauth2-resource-server` (модуляризованные autoconfig Boot 4 — без него старт падал на отсутствующем `JwtDecoder`); в `DataConfiguration` кастомный `SpringLiquibase` bean удалён (Boot 4 автоконфиг покрывает), `auditorAware` оставлен.
- Попутно исправлен баг `scripts/smoke.sh`: bash 3.2 (macOS) ломает вложенные `\"` внутри `"$(...)"` — JSON-тело разбивалось brace-expansion'ом (проявилось как 401 на дубль-регистрации); тело вынесено в переменную.

Итоговые проверки (стенд в контейнерах, JDK 17 runtime в образах):
- `./mvnw clean install` — все 4 модуля SUCCESS;
- `scripts/smoke.sh` — **18/18**;
- cashback `Tests run: 2, Failures: 0, Errors: 0`;
- springdoc 3.3.0: `/v3/api-docs` (openapi 3.0.1, 13 paths), `/swagger-ui` 200.

## 18. Раунд 11 — clean-room прогон по README (volumes/.env/~/.m2 с нуля)

Полный снос (`down -v`, удаление `.env`, изолированный `-Dmaven.repo.local=/tmp/cr-m2`) и прохождение README буквально. Найденное и исправленное:

1. **Критический баг миграции Boot 4 (найдено только чистой комнатой)**: в Boot 4 Liquibase-автоконфиг вынесен в модуль `spring-boot-liquibase`, который не приходит транзитивно — на тёплых томах это было невидимо (схемы уже существовали), на свежих БД liquibase не выполнялся вообще. Исправлено: явная зависимость `spring-boot-liquibase` в core и cashback.
2. **Стартерный `SpringLiquibase` bean глушит Boot-автоконфиг core** (`@ConditionalOnMissingBean(SpringLiquibase.class)`): в раунде 10 явный bean core убрали «за ненадобностью» — на чистой БД это проявилось отсутствием доменных таблиц. Bean возвращён в `DataConfiguration`.
3. **chats не стартовал на Boot 4** из-за остатков Spring Cloud (BOM 2022 + `spring-cloud-starter`: `NoClassDefFoundError WebServerInitializedEvent`) — зависимости удалены (в коде не использовались, как и в core).
4. **Документационные дыры README, закрытые по ходу**: порядок шагов (базы — до подъёма Keycloak, иначе тот стартует с полусхемой и падает; recreate БД после этого обязателен); `POSTGRES_PASSWORD` применяется только при первой инициализации тома (добавлено примечание); `.env.example` приведён в соответствие dev-профилю (admin/12345 вместо change-me — иначе блок «тесты» не проходит); «5 модулей» → 4; `package` → `clean install` (иначе `spring-boot:run -f marketplace-core` не находит starter на пустом кэше); устаревшая строка про «отдельный план» Keycloak/Boot 4.

**Итог clean-room (всё с нуля, linux-эквивалент не проверялся — CI job закроет)**: reactor 4/4 SUCCESS; свежая `marketplace_db` — 12 таблиц по Liquibase; свежая `marketplace_cashback` — 6 таблиц; `./mvnw test` cashback **2/2**; `scripts/smoke.sh` **18/18**; Keycloak на Postgres с импортированным realm и рабочим admin-клиентом (сгенерированный import'ом секрет совпадает, «unauthorized_client» оказался следствием п/1+битой первой миграцией схемы).

## 19. Остаток / рекомендации к следующему заходу (историч.)

- `auth.jwt-access-secret`, jjwt-стек и пак `auth/*` (JwtController/OtpController/ActivationController) теперь фактически в простое на HTTP-уровне — удаление входит в big-plan (Keycloak-регистрация).
- Realm-пользователи SELLER/MODERATOR не заведены — расширить `keycloak/realm-export.json` при тесте seller-операций.
- `spring-boot:run`+`~/.m2`: после правок стартера помнить про `clean install` (или включить модули в единый reactor-build с `install`).
- Секреты из истории Git считать скомпрометированными при появлении реального окружения.
- Локально остались запущены: core (:8080, профиль dev), chats (:8082), контейнеры postgres/keycloak.

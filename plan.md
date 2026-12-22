# План рефакторинга по результатам аудита

Проверено на коде репозитория 2026-12-22. Правила: один дифф — одна цель; никаких переписываний архитектуры и подсистем; правки, требующие решений владельца (публичный API, зависимости, деплой), — в отдельном списке внизу. Прежний «миграционный план» (Boot 4.2.1 + Keycloak) из этого файла изъят; в работу не брать.

## Бюджет и порядок

Лимит — 12 оборотов агентной сессии на весь репозиторий. Как уложиться:

- шаги 1–7 и 11–12 — независимые мелкие диффы, выполнять пакетом в один оборот (одна ветка/коммит на шаг, проверки параллельно);
- корневой `./mvnw package` сейчас нерабочий: `pom.xml` перечисляет несуществующие модули (`marketplace-auth`, `marketplace-configuration`, `marketplace-gateway`, `marketplace-backend`) — см. «Требует решения» №10. Сборку выполнять по модулям: `./mvnw -q -DskipTests package -f <модуль>/pom.xml` (для `marketplace-core` предварительно `./mvnw -q -DskipTests install -f marketplace-settings-starter/pom.xml`, т.к. core зависит от стартера); тесты — только `./mvnw -q test -f marketplace-cashback/pom.xml` (единственные автотесты в репо);
- при нехватке оборотов отсекать хвост нумерации (шаги 8–10, 13–14), а не дробить остальные.

Базовая проверка для каждого Java/Kotlin-шага: компиляция модуля. Для шагов, трогающих конфигурацию или запуск: `docker-compose up -d postgres` (корневой compose) и старт модуля `./mvnw spring-boot:run -f marketplace-core/pom.xml` (для cashback — порт 8081) до строки `Started`; для чата — открыть `http://localhost:<порт чата>/` и проверить вход/выход/сообщения.

## Шаг за шагом (можно доверить агенту)

1. **Удалить неиспользуемый класс `EmailingMessage`.**
   Файлы: `marketplace-core/src/main/java/kuznetsov/marketplace/core/emailing/dto/EmailingMessage.java` (в `src` ссылок на него нет — только само объявление).
   Проверка: `grep -rn EmailingMessage marketplace-core/src` пуст, кроме удалённого файла; `./mvnw -q -DskipTests package -f marketplace-core/pom.xml`.

2. **Убрать `@PostConstruct` из DTO.**
   Файлы: `marketplace-core/.../products/dto/PreorderParticipantDto.java` (стр. 3, 28) — DTO не является bean-ом, аннотация не выполняется.
   Проверка: компиляция core; smoke `GET /api/v1/preorders` (поле инициализации задать конструктором/геттером, если `@PostConstruct` реально на что-то влиял — проверить глазами до удаления).

3. **Убрать `@RefreshScope` с `App`.**
   Файлы: `marketplace-core/src/main/java/kuznetsov/marketplace/core/App.java`.
   Проверка: компиляция; старт core (см. преамбулу). Саму зависимость spring-cloud не трогаем — это шаг «Требует решения».

4. **Удалить мёртвую Spring Cloud-обвязку: `RestConfiguration` и `UserContextInterceptor`/`UserContext*`.**
   Файлы: `marketplace-core/.../proxy/RestConfiguration.java`; классы `UserContext*` в `kuznetsov/marketplace/utils`.
   Проверка: `grep -rn "RestTemplate\|UserContext" marketplace-core/src marketplace-cashback/src` не даёт потребителей после удаления; компиляция. Если найдётся инъекция `RestTemplate` — остановить шаг и сообщить.

5. **Вычистить следы Config Client из `application.yml` core.**
   Файлы: `marketplace-core/src/main/resources/application.yml` — удалить `spring.config.import: ""`, `spring.cloud.compatibility-verifier`, блок `spring.cloud.config` (config уже выключен: `enabled: false`).
   Проверка: старт core с `docker-compose up -d postgres`; приложение поднимается, `/actuator/health` = UP.

6. **Починить вложенность actuator-настроек в `application.yml` core.**
   Файлы: `marketplace-core/src/main/resources/application.yml` — блоки `endpoint: health/metrics/info` сейчас физически вложены в `auth:` после `jwt-access-secret`; перенести их под `management:` (`management.endpoint.health`, `management.metrics.tags`, `management.info.env`). Значения `auth.jwt-*` оставить на месте.
   Проверка: старт core, `curl :8080/actuator/health` показывает components; поведение `/actuator/*` не изменилось кроме восстановления настроек.

7. **Удалить неиспользуемый метод `toResponses`.**
   Файлы: `marketplace-cashback/.../mapper/CashbackResponseMapper.java` (стр. 39; вызовов в `src` нет).
   Проверка: `grep -rn toResponses marketplace-cashback/src` пуст; `./mvnw -q package -f marketplace-cashback/pom.xml` (тесты модуля выполнятся).

8. **Заменить `RuntimeException` в `CashbackDao` на доменное исключение.**
   Файлы: `marketplace-cashback/.../dao/CashbackDao.java` (стр. 39–55); новый класс `kuznetsov.marketplace.cashback.exception.CashbackException extends RuntimeException`. `GlobalExceptionHandler` не менять — он ловит `RuntimeException`, JSON-контракт ошибок сохраняется.
   Проверка: `./mvnw -q test -f marketplace-cashback/pom.xml`; smoke: `POST /api/v1/cashback` на несуществующую карту — тот же ответ, что до правки (`git stash` для сравнения).

9. **Убрать лишние вызовы маппера / дубли в `UserServiceImpl` и выровнять сравнения сущностей по id в `PreorderServiceImpl`/`ProductServiceImpl`.**
   Файлы: `marketplace-core/.../user/service/UserServiceImpl.java`, `.../products/service/PreorderServiceImpl.java`, `.../products/service/ProductServiceImpl.java`.
   Проверка: компиляция; перед удалением каждого вызова убедиться grep-ом, что результат не используется; smoke: регистрация/подтверждение email, листинг товаров и предзаказов.
   Примечание: шаг выполняет только то, что подтверждено чтением кода на месте; если поведение меняется — не сливать, а перенести в «Требует решения».

10. **Общий `isValidUrl` и общий helper пагинации.**
    Файлы: `marketplace-core/.../products/service/ProductValidatorImpl.java`, `PreorderValidatorImpl.java` → один утилитный метод на `java.net.URI`; `ProductServiceImpl`/`ProductCategoryServiceImpl`/`PreorderServiceImpl` → общий сборщик страницы из `Page`.
    Проверка: компилируется; добавить 1 модульный тест на утилиту URL в `marketplace-core/src/test` (единственный новый тест, без новых зависимостей — `spring-boot-starter-test` уже в POM); smoke листингов `?page=`.

11. **Kotlin: конструкторная инъекция вместо `@Autowired lateinit`.**
    Файлы: `marketplace-chats/src/main/kotlin/kuznetsov/marketplace/chat/web/ChatStompController.kt` (стр. 24–25).
    Проверка: `./mvnw -q -DskipTests package -f marketplace-chats/pom.xml`; smoke чата (вход/сообщение/выход).

12. **Клиент чата: привести тип события выхода к значению enum сервера.**
    Файлы: `marketplace-chats/src/main/resources/static/js/main.js` (стр. 110 `'LEAVE'`); сначала открыть `marketplace-chats/src/main/kotlin/.../MessageType.kt` и взять фактическое значение (по аудиту — `LEFT`). Менять только строку клиента под сервер, сервер не трогать.
    Проверка: smoke чата — событие выхода оформляется как `event-message` (иконка/стиль), JOIN работает как раньше.

13. **Стартер настроек: привести `SettingRepoStarter` к типу `@Id` сущности.**
    Файлы: `marketplace-settings-starter/.../repo/SettingRepoStarter.java` (сейчас `JpaRepository<SettingStarter, Long>`); открыть `SettingStarter.java` и сверить `@Id`.
    Проверка: компиляция starter и core (core зависит от starter как artifact — собрать starter с `install`, затем core); smoke `GET /settings-starter/v1/settings` (URL не менять).
    Если `Long` корректен — шаг закрывается без диффа.

14. **Гигиена репозитория.**
    Файлы: `.gitignore` (добавить `.DS_Store`, `target/`, `.idea/`, `.aider*`, `*.log`); `git rm --cached` уже отслеживаемого `.DS_Store`/`.idea`/артефактов сборки.
    Проверка: `git status` чист после пересборки; сборка не сломана.

## Решения интервью 2026-12-22 (было «Требует решения»)

Решено положительно — новые шаги реализации (каждый = отдельный дифф):

- **A. Lombok 1.18.48 фиксируем** (уже в POM, шаг отменён на откат). В README указать поддерживаемые JDK.
- **B. Удалить демо-код**: `TestController`, `DebugController`, `TestDataConfig` (cashback), `emulateLatency()`/`fallbackGetProductById`, `getPagedSellerProducts`, `deleteSellerProductById`. Проверка: компиляция core/cashback, grep по удалённым маршрутам.
- **C. `getCategoryById` → `@PathVariable`** (маршрут `/api/v1/categories/{id}`). Проверка: компиляция + curl без `?id=`.
- **D. Секреты на env**: базовые `application.yml` только `${ENV_VAR}` без дефолтов; dev-профиль с локальными значениями; `.env.example`; compose/k8s читают env (datasource, emailing, `auth.jwt-access-secret`, keycloak client-secret, `KEYCLOAK_ADMIN_PASSWORD`, `POSTGRES_PASSWORD`). Проверка: старт с `.env`, старт dev-профиля.
- **E. Зависимости core**: удалить `spring-cloud-*` (BOM `spring-cloud-dependencies`, config, loadbalancer/context) и `spring-retry`. Проверка: `package -f marketplace-core/pom.xml`.
- **F. Quartz в cashback**: убедиться, что `CashbackScheduler` — только `@Scheduled` и нет `JobDetail`/`Scheduler`, затем убрать зависимость/конфиг. Проверка: `package -f marketplace-cashback/pom.xml` + тесты с БД.
- **G. Стартер настроек**: URL → `/api/v1/settings`, переименовать `SettingStarter/SettingRepoStarter/SettingServiceStarter/SettingMapperStarter/SettingControllerStarter` → `Setting/SettingRepository/SettingService/SettingMapper/SettingController` (включая `SettingEntityRegistrar`, автоконфиг, потребителя в core). Проверка: сборка starter+core, smoke `/api/v1/settings`.
- **H. Удалить мёртвые директории**: `gists/`, `core/`, `marketplace-orders/`, `marketplace-kafka/`, `marketplace-dispatcher/`, `marketplace-config/`, `marketplace-cashback/docker-compose.yml`, `docker/`, оба `HELP.md`; в корневом `pom.xml` заменить несуществующие модули (`marketplace-auth/configuration/gateway/backend`) на реальные `marketplace-core/cashback/chats/settings-starter`. Проверка: `./mvnw -DskipTests package` из корня собирает все 4 модуля; grep ссылок на удалённые пути в README/compose.
- **I. Keycloak issuer-uri**: открыть корневой `docker-compose.yml`, взять фактический HTTP-порт Keycloak, задать один env `KEYCLOAK_ISSUER_URI` для resourceserver и client; порты 8082/8083 из yml убрать. Проверка: старт core, `/oauth2`-конфиг не падает на старте.
- **J. marketplace-chats**: поднять `kotlin.version` до актуальной 2.x (совместимой с Boot 3.0.6 — проверить компиляцией), обновить CDN SockJS/STOMP в `index.html`. Проверка: `package -f marketplace-chats/pom.xml` (ранее падал на Kotlin 1.7.22/JDK 26), ручной smoke чата.
- **K. Сущности**: `@ToString.Exclude` для `password` и lazy-связей, `equals/hashCode` по id — точечно по списку сущностей core. Проверка: компиляция, smoke листингов (lazy без изменений).
- **L. `user_auth.name` → `email`**: миграция ещё не накатывалась — исправить существующий Liquibase-changeset (колонку в `createTable` и `@Column` сущности), отдельный `renameColumn` не нужен. Проверка: чистая БД + старт core с liquibase.

По-прежнему отложено владельцем:
- Полная миграция на Boot 4.2.1/Keycloak — `.kilo/plans/1797944039558-quick-wins-plan.md` (в работу не брать).
- Ротация секретов из истории Git (считать скомпрометированными при появлении реального деплоя).

# План раунда 8 (следующий заход, лимит 12 оборотов)

Контекст проверен на коде 2026-12-22: remote GitHub (`apkuznetsov/microservices-marketplace`), `spring-kafka` и `spring-boot-starter-oauth2-client` в Java-коде не используются (0 ссылок), `scripts/smoke.sh` (18 проверок) и `CashbackServiceTest` зелёные на dev-стенде. Правила те же: один дифф — одна цель; architecture rewrite не proposing; при нехватке бюджета отсекать хвост, не дробить.

Общая проверка каждого шага: `./mvnw -DskipTests package` (reactor) + `bash scripts/smoke.sh` (стенд поднят, core с профилем dev) + `./mvnw test -f marketplace-cashback/pom.xml` где затрагивается cashback.

## Agent-safe шаги

1. **Убрать `org.springframework.kafka:spring-kafka` из `marketplace-core/pom.xml`.**
   Файлы: `marketplace-core/pom.xml` (кода-потребителя нет; конфиг-блог `spring.kafka` в yml отсутствует — проверено).
   Проверка: reactor-сборка; старт core; smoke.

2. **Убрать неиспользуемый `spring-boot-starter-oauth2-client` + секции `client:`/`provider:` из yml.**
   Файлы: `marketplace-core/pom.xml`; `marketplace-core/src/main/resources/application.yml` и `application-dev.yml` (в коде нет `oauth2Login`/`ClientRegistration` — ресурс-серверу нужен только `resourceserver`).
   Проверка: сборка; старт; smoke (публичные/защищённые маршруты не меняются).

3. **Keycloak: не-деприкейтед переменные bootstrap-админа.**
   Файлы: `docker-compose.yml` (`KEYCLOAK_ADMIN*` → `KC_BOOTSTRAP_ADMIN*`), при необходимости `.env.example` (имена переменных env не меняются — только имена внутри compose).
   Проверка: `docker compose up -d keycloak`, лог без KC-SERVICES0110, admin-токен выдаётся, smoke.

4. **CI workflow: сборка + модульные/интеграционные тесты.**
   Файлы: новый `.github/workflows/ci.yml` — job `backend`: JDK 17 temurin, `./mvnw -DskipTests package`, сервис-контейнер postgres (создать БД `marketplace_cashback`), `./mvnw test -f marketplace-cashback/pom.xml`.
   Проверка: зелёный прогон на push (или `act -j backend` локально, если act установлен).

5. **CI job `smoke`: стенд + скрипт.**
   Файлы: `.github/workflows/ci.yml` — второй job: `docker compose up -d`, `clean install` стартера, старт core (`spring-boot:run` в фоне, wait health), `bash scripts/smoke.sh`.
   Проверка: зелёный прогон; smoke печатает `passed=18 failed=0`.

6. **`KeycloakAdminClient`: `RestTemplate` → `RestClient` (Spring 6.1, без новых зависимостей) + кэш admin-токена до истечения.**
   Файлы: `marketplace-core/.../keycloak/KeycloakAdminClient.java`.
   Проверка: сборка; smoke (секции customer lifecycle полагаются на этот клиент).

7. **Вынести матчинг публичных маршрутов из `SecurityConfiguration` в свойства.**
   Файлы: `SecurityConfiguration.java`, `application.yml`/`application-dev.yml` (`security.public-get:` список).
   Проверка: сборка; smoke (401/200-сетка unchanged).

8. **`.dockerignore` для трёх приложений + lint compose (`docker compose config -q`).**
   Файлы: новые `marketplace-core/.dockerignore`, `marketplace-cashback/.dockerignore`, `marketplace-chats/.dockerignore`.
   Проверка: сборка не затрагивается; `git status`.

## Требует решения (выполнять после подтверждения)

9. **Docker-образы приложений и сервисы в compose** (`core/cashback/chats` + сети/переменные env): меняет топологию деплоя; после решения — шаги: Dockerfile (eclipse-temurin:17-jre, COPY jar), секции compose c `SPRING_PROFILES_ACTIVE`, smoke против compose-стенда.
10. **Миграция Spring Boot 3.4 → 4.2.x**: крупные зависимости (Spring Framework 7, Hibernate 7, springdoc 3.x, отсутствие `resilience4j-spring-boot2`). После решения — пилот по одному модулю (cashback, есть тесты), затем starter → chats → core; каждый модуль отдельным диффом с прогоном его проверок.
11. ~~Headless e2e для браузерного клика VERIFY_EMAIL~~ — **отклонено владельцем (2026-12-22)**: финальный клик подтверждается админ-API в `scripts/smoke.sh`, отдельный браузерный слой не нужен.
12. **Ротация секретов истории Git** (BFG/`git filter-repo` + force-push — только при переходе на реальный прод).
13. **Удаление из `report.md` исторических разделов 13–15** после закрытия раунда 8 (решение о формате отчёта).

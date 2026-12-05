# CSS-3008 · Лабораторная 6 — Интеграции, Docker, CI, заморозка

**Курс:** Corporate Development (CSS-3008)  
**Недели:** 13–14 · **Срок сдачи:** неделя 14 · **Баллы:** 20  
**Язык:** английский (задание) · Java 21 (код) · PostgreSQL

Этот файл — само задание. Загрузите его на платформу курса. **Нет Java-архива.** Вы работаете в Git-репозитории из лабораторных 1–5, на **теме, которую ваша команда уже выбрала**.

Лекции 13-й и 14-й недель — это спецификация. Эта лабораторная — то, что вы сдаёте. Образ ни на какой хостинг не загружается. После того как локальный health отвечает 200 и Actions зелёный, проект замораживается до защиты на 15-й неделе.

---

## Ваш продукт

Оставьте продукт из лабораторных 1–5. Используйте те же сущности, статусы, роли и бизнес-ключ, которые вы уже защищаете.

**Не** начинайте вторую тему, второй сервис или новую таблицу. Исходящий вызов использует URL и timeout `app.downstream`, которые вы привязали в лабораторной 4. Закрытая смена статуса из лабораторной 5 остаётся.

Один вызов во внешнюю систему. Напишите в README, **завершает** ли timeout действие или **проваливает** его. Именно это предложение вас попросят защитить на итоговом экзамене.

| В лекции (helpdesk) | Вы пишете (пример с закупками) |
| --- | --- |
| `POST /notifications` после коммита assign | Проверка бюджета **до** approve |
| Timeout сохраняет `ASSIGNED`. Портал видит 200. | Timeout **не** выполняет approve. Портал видит **503** `DOWNSTREAM`. |
| Повторный assign не отправляет второе письмо | Повторный approve не вызывает бюджетный сервис снова |
| `correlationId=desk-4421` | `correlationId=` префикс вашего продукта |
| Образ `helpdesk:local` | Образ назван по вашему продукту |

Если ваш продукт — helpdesk, вы защищаете путь «письмо после коммита». Иначе перенос фразы «портал всё равно видит 200» на проверку, которая обязана пройти успешно, — лабораторная не засчитана.

---

## Что это за лабораторная

Две части, одна сдача.

| Неделя | Вы добавляете | Вы не добавляете |
| --- | --- | --- |
| 13 | `RestClient` с timeout из yaml. Доменные ошибки для timeout, 429 и 5xx. Один correlation id в заголовке, в теле ошибки, в исходящем вызове и в одной строке лога. | Retry вокруг POST. Kafka. Публичный `/actuator/metrics`. |
| 14 | Dockerfile, GitHub Actions `mvn verify`, локальный health 200, CHANGELOG. Затем стоп. | Новый эндпоинт, третью роль, секрет в образе, публичный хост. |

Другая команда никогда не открывает вашу IDE. Они запускают ваш образ на ноутбуке, читают CHANGELOG и выполняют `mvn -q verify`.

---

## Что сдать

1. Тот же семестровый Git-репозиторий и тот же продукт, что в лабораторных 1–5.
2. Раздел README **Downstream**: путь URL, который вы вызываете; обязателен ли вызов для смены статуса или это побочный эффект после коммита; что происходит со строкой и каким будет HTTP-статус при timeout.
3. `RestClient`, построенный из `DownstreamProperties`. Connect timeout и read timeout — это тот самый `Duration`. В `application-dev.yaml` по-прежнему `timeout: 2s`. Значение 200ms есть только в тесте timeout.
4. Timeout и HTTP 429 / 5xx превращаются в доменное исключение со смыслом «недоступен». Прочие 4xx — в доменное исключение со смыслом «отклонено». Оба наследуют `RuntimeException`, лежат в `domain` и не импортируют Spring. POST выполняется один раз.
5. Обязательный вызов, который завершился timeout или вернул 5xx, — **503**, `code` `DOWNSTREAM`, сообщение `downstream unavailable`, колонка статуса не меняется. 4xx от них на таком обязательном вызове — **422**, `code` `DOWNSTREAM_REJECTED`, сообщение `downstream rejected the request`. Побочный эффект после коммита перехватывает оба доменных исключения, сохраняет новый статус, возвращает статус успеха из лабораторной 5, пишет в лог correlation id и не вызывает downstream повторно для того же перехода.
6. `CorrelationFilter` выполняется до Spring Security. Он выбирает один id, возвращает его в `X-Correlation-Id` и кладёт в MDC. Advice и обработчики 401 / 403 читают этот id. Исходящий POST отправляет тот же заголовок. Одна строка лога содержит `correlationId=` и не содержит title, ИИН, пароля или токена.
7. `Dockerfile` и `.dockerignore` в корне репозитория. `docker build` проходит успешно. `docker run` с prod-переменными окружения против PostgreSQL на хосте возвращает **200** `{"status":"UP"}` на `/actuator/health`.
8. `.github/workflows/ci.yml` запускает `mvn -B -ntp verify` на каждый push и каждый pull request, против Postgres 16. В файле нет deploy-джобы.
9. Запущенный контейнер из шага 7: `GET /actuator/health` — **200**, `GET /actuator/env` — **404**, оба на localhost. В README есть команда `docker run` и URL зелёного прогона verify в Actions. Никакого публичного URL.
10. `CHANGELOG.md` перечисляет Rating 2 и заканчивается строкой о заморозке. `mvn -q verify` зелёный. Ни нового эндпоинта, ни новой таблицы после того, как локальная проверка health заработала.

---

## Неделя 13 — один вызов, один id

### 1. Сначала опишите отказ, потом клиент

Поместите это в README. Используйте свой путь и свои названия статусов.

| | Обязательный вызов (бюджет, HR) | Побочный эффект после коммита (письмо) |
| --- | --- | --- |
| Когда | До смены статуса | После того как строка закоммичена |
| Timeout или 5xx | **503** `DOWNSTREAM`. Строка не меняется. | Статус успеха. Строка остаётся в новом статусе. |
| Что логируете | `correlationId` и доменную ошибку | `correlationId` и то, что notifier упал |
| Второй раз | Не вызывать снова, если статус уже сменился | Не вызывать снова, если этот переход уже произошёл |

Выберите один столбец. Тесты фиксируют этот столбец. Обработчик, который возвращает 200 для обязательной проверки, — лабораторная не засчитана. Обработчик, который откатывает закоммиченный assign из-за медленной почты, — тоже не засчитана.

### 2. Порт остаётся. Адаптер открывает сокет.

Интерфейс из 4-й недели остаётся в `domain`. HTTP-клиент живёт в `client` (или в пакете адаптеров, который вы уже используете). В `domain` по-прежнему нет импортов `org.springframework` и `java.net.http`.

```java
public class DownstreamUnavailable extends RuntimeException {
  public DownstreamUnavailable(String message) { super(message); }
}

public class DownstreamRejected extends RuntimeException {
  public DownstreamRejected(String message) { super(message); }
}
```

Названия могут соответствовать вашему продукту. Разделение — нет: «попробуйте позже» и «мы отправили плохой запрос» — это разные типы.

### 3. Постройте клиент из record, который у вас уже есть

`DownstreamProperties` — по-прежнему `baseUrl` + `timeout`. Не добавляйте второе свойство timeout. Не кладите `200ms` в `application-dev.yaml`. Тест 12-й недели по-прежнему ожидает две секунды.

```java
static RestClient downstream(RestClient.Builder builder, DownstreamProperties props) {
  var factory = new SimpleClientHttpRequestFactory();
  factory.setConnectTimeout(props.timeout());
  factory.setReadTimeout(props.timeout());
  return builder
      .baseUrl(props.baseUrl().toString())
      .requestFactory(factory)
      .requestInterceptor((req, body, exec) -> {
        String id = MDC.get("correlationId");
        if (id != null) {
          req.getHeaders().set("X-Correlation-Id", id);
        }
        return exec.execute(req, body);
      })
      .build();
}
```

`@Bean` вызывает это с внедрённым `RestClient.Builder`, поэтому вызов замеряется Micrometer. Тест timeout вызывает это с `RestClient.builder()` и не поднимает Spring. `new RestClient()` и литерал URL в Java — лабораторная не засчитана.

`WebClient` — реактивный клиент. Это приложение — сервлетное. MDC не пойдёт за `WebClient`. Используйте `RestClient`.

### 4. Сопоставьте их ответ. Не делайте POST дважды.

```java
RuntimeException map(int status) {
  if (status == 429 || status >= 500) {
    return new DownstreamUnavailable("downstream " + status);
  }
  return new DownstreamRejected("downstream " + status);
}
```

| Их ответ | Доменное исключение | Второй POST в этом запросе |
| --- | --- | --- |
| 2xx вовремя | нет | нет |
| Timeout, connection refused | `DownstreamUnavailable` | нет |
| 429, 500, 503, 504 | `DownstreamUnavailable` | нет |
| 400, 401, 404, 409 | `DownstreamRejected` | нет |

`toBodilessEntity()` бросает `RestClientResponseException` на 4xx и 5xx. Timeout — это `ResourceAccessException`, и у него нет статуса. Доменный метод никогда не видит ни один из этих типов Spring.

Цикл `for` вокруг этого POST — лабораторная не засчитана. Retry уместен на GET, единственной ошибкой которого была сеть, и только если в вашем продукте есть такое чтение. 404 на таком GET не повторяется. Если такого чтения нет, напишите в README «no read to retry» и не выдумывайте его.

Если строка уже в целевом статусе, сервис возвращает её и не вызывает клиент. Безопасный повтор из портала не должен отправить второе письмо или зарезервировать бюджет дважды.

### 5. Докажите timeout на настоящем сокете

JDK `HttpServer`, без дополнительных jar. Обработчик спит одну секунду, затем отвечает 204. Клиент строится с `Duration.ofMillis(200)`. Без контекста Spring и без PostgreSQL.

```java
HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
server.createContext("/notifications", ex -> {
  Thread.sleep(1000);
  ex.sendResponseHeaders(204, -1);
  ex.close();
});
server.start();
```

`assertThrows` вашего типа «недоступен». Останавливайте сервер в `finally`. Тест, который подменяет `ResourceAccessException` без сокета, не засчитывается. Тест, который правит timeout в yaml, не засчитывается.

Второй тест сразу отвечает **503** и считает запросы. Бросается тип «недоступен», счётчик равен **1**. Здесь timeout может остаться 2 секунды. Отказ — в статусе, а не во времени.

### 6. 503 только когда вызов был обязательным

Та же форма `ApiError`, что в лабораторной 4: `code`, `message`, `correlationId`.

```java
@ExceptionHandler(DownstreamUnavailable.class)
ResponseEntity<ApiError> down() {
  return ResponseEntity.status(503).body(new ApiError(
      "DOWNSTREAM", "downstream unavailable", correlation()));
}
```

`DownstreamRejected` — ваша доменная ошибка для плохого запроса к ним. На **обязательном** вызове сопоставьте её с **422**, `code` `DOWNSTREAM_REJECTED`, сообщение `downstream rejected the request`, та же форма `ApiError`. Тест с быстрым **400** от мока фиксирует этот статус и количество вызовов 1. На **побочном эффекте** перехватывайте её так же, как timeout: залогируйте id, верните статус успеха, оставьте новую строку на месте. Не возвращайте 200 для обязательного вызова, который упал. Не возвращайте 422 для побочного эффекта, который уже закоммичен.

Путь «письмо после коммита» не использует этот обработчик. Assign уже вернул свой статус успеха. Catch логирует и возвращает тикет.

`springdoc` перечисляет **503** и **422** на операции, которая выполняет обязательный вызов. Продукт с побочным эффектом перечисляет статус успеха, который у него уже был, а README говорит, что 503 и 422 к этой операции не относятся.

### 7. Один correlation id, выбранный первым

На 9-й неделе id генерировался внутри advice, поэтому у 201 его не было, и у строки лога, записанной раньше, его не было. 401 и 403 пишутся в фильтрах безопасности, поэтому они генерировали второй id. Удалите эти места генерации.

```java
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class CorrelationFilter extends OncePerRequestFilter {
  @Override
  protected void doFilterInternal(
      HttpServletRequest req, HttpServletResponse res, FilterChain chain)
      throws ServletException, IOException {
    String id = clean(req.getHeader("X-Correlation-Id"));
    res.setHeader("X-Correlation-Id", id);
    MDC.put("correlationId", id);
    try {
      chain.doFilter(req, res);
    } finally {
      MDC.clear();
    }
  }
}
```

`HIGHEST_PRECEDENCE` — это раньше Spring Security. 401 по-прежнему несёт id, который выбрал этот фильтр.

```java
static String clean(String raw) {
  if (raw == null || raw.isBlank() || raw.length() > 64) {
    return UUID.randomUUID().toString();
  }
  if (raw.chars().anyMatch(Character::isWhitespace)) {
    return UUID.randomUUID().toString();
  }
  return raw;
}
```

Advice, authentication entry point и access-denied handler вызывают один и тот же метод чтения:

```java
String correlation() {
  String id = MDC.get("correlationId");
  return id == null || id.isBlank() ? "missing" : id;
}
```

`missing` означает, что фильтр не сработал. Второй `UUID.randomUUID()` в advice — лабораторная не засчитана.

| Место | То же значение |
| --- | --- |
| Заголовок запроса `X-Correlation-Id`, если он чистый | это значение |
| Заголовок ответа | это значение |
| `correlationId` в теле 400, 401, 403, 503 | это значение |
| Заголовок исходящего POST | это значение |
| Строка лога | `correlationId=` это значение |

Пустой заголовок, заголовок длиннее 64 символов или заголовок с пробелом превращается в один сгенерированный UUID. Этот UUID по-прежнему один и тот же в ответе, теле и логе.

### 8. Строка лога

```yaml
logging:
  pattern:
    level: "%5p correlationId=%X{correlationId:-}"
```

`%X` читает MDC. Строка вне фильтра печатает `correlationId=-`.

Одной INFO-строки из пути timeout или 503 достаточно. Она содержит id. Она не содержит title ресурса, ИИН, номер телефона, пароль или `Bearer`.

| Строка | Вердикт |
| --- | --- |
| `correlationId=desk-4421 downstream unavailable` | Годится |
| `ticket=<uuid> agent=dana` | Годится. Идентификаторы, а не биография. |
| Title тикета, имя человека или ИИН | Лабораторная не засчитана |
| Сырой JWT или `Bearer eyJ` | Лабораторная не засчитана |

В README назовите два сигнала, которые вы поставляете: **логи** и **метрики**. Метрики — внутри процесса, потому что `RestClient.Builder` — тот, за которым наблюдает Boot. `GET /actuator/metrics` остаётся **404**. `exposure.include` по-прежнему `health,info`.

### 9. Зафиксируйте тестами

`@WebMvcTest` импортирует `CorrelationFilter` и вашу конфигурацию безопасности. Замокайте прикладной сервис.

- С заголовком `X-Correlation-Id: desk-4421` (или вашим префиксом) заголовок ответа — это значение.
- Без заголовка заголовок ответа — UUID, и тело ошибки использует тот же UUID.
- Заголовок из 65 символов заменяется. Тело и заголовок ответа совпадают.
- Тела 401 и 403 из лабораторной 5 используют этот id. Другого они не генерируют.

Сокет-тесты из шага 5 остаются без Spring. Один тест сервиса фиксирует ваш столбец из README:

- Обязательный вызов: клиент бросает тип «недоступен», HTTP-статус 503, `code` — `DOWNSTREAM`, колонка статуса не меняется. 400 от мока — 422 `DOWNSTREAM_REJECTED`, строка не меняется.
- Побочный эффект: строка коммитится, метод возвращает новый статус, 503 и 400 от мока оба остаются на этом статусе успеха, а второй вызов для того же перехода не обращается к клиенту.

`mvn -q verify` зелёный. Счётчики лабораторной 3 не меняются. 201, 400, 404 и 409 из лабораторной 4 по-прежнему проходят с токеном. Health по-прежнему 200 без токена.

---

## Неделя 14 — образ, пайплайн, затем стоп

### 10. Образ — это JRE и один jar

`Dockerfile` в корне репозитория. Maven работает на стадии сборки. На стадии запуска нет Maven, нет исходников и нет пароля.

Два модуля (`domain` и `app`), как в лекции:

```dockerfile
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
COPY domain/pom.xml domain/
COPY app/pom.xml app/
COPY domain/src domain/src
COPY app/src app/src
RUN mvn -B -ntp -DskipTests -pl app -am package

FROM eclipse-temurin:21-jre-jammy
WORKDIR /app
RUN useradd --system --uid 10001 app
COPY --from=build /src/app/target/*.jar app.jar
USER app
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
```

Один модуль: скопируйте `pom.xml` и `src`, выполните `mvn -B -ntp -DskipTests package` и скопируйте `/src/target/*.jar`. `-DskipTests` допустим только в этой сборке образа. Actions уже прогнал тесты.

`.dockerignore`:

```
target
.git
.idea
.env
*.md
```

`COPY . .` — лабораторная не засчитана. `ENV` или `ARG` для `CSS_DB_PASSWORD` или `CSS_JWT_SECRET` — лабораторная не засчитана. Пользователь процесса — `app`, не root.

В `application.yaml`:

```yaml
server:
  port: ${PORT:8080}
```

Значение по умолчанию уместно для порта. Для пароля оно по-прежнему неуместно. Локальные запуски остаются на 8080, когда `PORT` не задан. В этой лабораторной вы `PORT` не задаёте.

### 11. Докажите образ на своём ноутбуке

PostgreSQL запущен на хосте, с учебной базой из лабораторной 3. `localhost` внутри контейнера — это сам контейнер.

```text
docker build -t <your-product>:local .
docker run --rm -p 8080:8080 ^
  -e SPRING_PROFILES_ACTIVE=prod ^
  -e CSS_DB_URL=jdbc:postgresql://host.docker.internal:5432/css ^
  -e CSS_DB_USER=css ^
  -e CSS_DB_PASSWORD=css ^
  -e CSS_JWT_SECRET=<32+ characters, the dev secret is fine here> ^
  -e APP_DOWNSTREAM_BASEURL=http://host.docker.internal:9090 ^
  <your-product>:local
```

`GET http://localhost:8080/actuator/health` — **200** и `{"status":"UP"}`. Детали скрыты. Flyway применяет `V1` к базе на хосте. В образе нет никакой базы данных.

Вставьте эту команду в README с именем образа. Prod-секрета в этом файле нет.

### 12. CI — это GitHub Actions

`.github/workflows/ci.yml`:

```yaml
name: ci
on: [push, pull_request]
permissions:
  contents: read
jobs:
  verify:
    runs-on: ubuntu-latest
    timeout-minutes: 20
    services:
      postgres:
        image: postgres:16
        env:
          POSTGRES_USER: css
          POSTGRES_PASSWORD: css
          POSTGRES_DB: css
        ports:
          - 5432:5432
        options: >-
          --health-cmd "pg_isready -U css -d css"
          --health-interval 10s
          --health-timeout 5s
          --health-retries 5
    steps:
      - uses: actions/checkout@v7
      - uses: actions/setup-java@v6
        with:
          distribution: temurin
          java-version: "21"
          cache: maven
      - run: mvn -B -ntp verify
```

Джоба verify использует профиль **dev**. `application-dev.yaml` уже указывает на `localhost`, пользователь `css`, пароль `css`. Этот пароль существует только на раннере. Не направляйте эту джобу на prod.

`mvn package -DskipTests` в Actions — лабораторная не засчитана. Файл workflow заканчивается на `verify`. Deploy-джоба, deploy hook и секрет с именем `RENDER_DEPLOY_HOOK` — не часть этой сдачи.

Вставьте в README URL зелёного прогона verify. Если репозиторий приватный, достаточно скриншота с именем джобы и коммитом, а в логе должны быть видны `mvn verify` и сервис Postgres.

### 13. Никакой загрузки на хостинг

Лекция показывает бесплатный хостинг. Эта лабораторная — нет. Не создавайте аккаунт Render, сервис Koyeb или любой другой публичный URL. Никуда не пушьте образ. Не добавляйте deploy-джобу.

Доказательство health — ноутбук из шага 11:

```text
GET http://localhost:8080/actuator/health
HTTP/1.1 200
{"status":"UP"}

GET http://localhost:8080/actuator/env
404
```

`heapdump` на том же процессе — 404. В README есть команда `docker run` и зелёный прогон Actions. В нём нет ссылки на `onrender.com`.

### 14. CHANGELOG, затем заморозка

`CHANGELOG.md` в корне репозитория:

```markdown
## Rating 2
- REST: POST, GET, 201, 400, 404, 409
- Security: login, two roles, 401, 403
- Config: dev and prod, health and info
- Integration: timeout, correlation id, one log line
- Delivery: Dockerfile, Actions verify, local health 200
- Frozen: bug fixes only until the defense
```

Используйте свои названия статусов, если они отличаются. Каждая строка — то, что уже есть в репозитории. В этом списке нет публичного URL.

После того как локальный health — 200 и прогон Actions зелёный, до 15-й недели допустимы только коммиты: падающий тест, ошибка запуска из-за отсутствующей переменной окружения, README, диаграмма и CHANGELOG. Новый эндпоинт, новая таблица, третья роль, Kafka, Redis или второй сервис — лабораторная не засчитана.

История отказа для 15-й недели может быть про контейнер: `localhost` внутри образа — это не база на ноутбуке, или отсутствующий `CSS_JWT_SECRET` остановил запуск, а значение осталось вне git.

---

## Готово, когда

- README описывает downstream-вызов и то, завершает ли timeout действие или проваливает его. Тест фиксирует эту строку таблицы, колонку статуса и единственный POST.
- Тест timeout спит одну секунду на `127.0.0.1` и сдаётся через 200ms. Dev yaml по-прежнему `2s`. 429 и 5xx сопоставлены с типом «недоступен». Прочие 4xx — с типом «отклонено».
- Один correlation id есть в заголовке ответа, теле ошибки, исходящем вызове и строке лога. В этой строке нет персональных данных и токена. `/actuator/metrics` — 404.
- `docker build` создаёт образ, который запускается не от root. Health этого контейнера — 200 против Postgres на хосте.
- GitHub Actions запускает `mvn verify` против Postgres. Deploy-джобы нет. Локальный `/actuator/health` — 200, `/actuator/env` — 404.
- `CHANGELOG.md` перечисляет Rating 2 и заморозку. В README есть команда `docker run` и зелёный прогон. Никакого публичного URL.

---

## Чеклист PR (вставить в pull request)

- [ ] ID задач в заголовке
- [ ] Тот же продукт, что в лабораторных 1–5. Раздел Downstream называет вызов, «завершает или проваливает» и состояние строки после
- [ ] `RestClient` из `DownstreamProperties`. Оба timeout — этот `Duration`. Dev yaml по-прежнему `2s`
- [ ] Timeout и 429/5xx → тип «недоступен». Прочие 4xx → тип «отклонено». Оба типа живут в `domain`. Обязательный вызов: 503 и 422, строка не меняется. Побочный эффект: оба перехватываются, статус успеха остаётся
- [ ] Сокет-тест: сон одну секунду, клиент 200ms, тип «недоступен». Мок 503: счётчик вызовов равен 1
- [ ] Обязательный вызов → 503 `DOWNSTREAM`, строка не меняется. Побочный эффект → статус успеха, второго вызова нет
- [ ] `CorrelationFilter` на `HIGHEST_PRECEDENCE`. Advice и 401/403 читают MDC. Исходящий POST повторяет заголовок
- [ ] Шаблон лога содержит `correlationId=%X{correlationId:-}`. В строке нет title, ИИН, пароля или bearer-токена
- [ ] Только `/actuator/health` и `/actuator/info`. `metrics`, `env` и `heapdump` — 404
- [ ] `Dockerfile` — это JRE и один jar, пользователь `app`, без секрета. `.dockerignore` исключает `target` и `.env`
- [ ] `server.port` — `${PORT:8080}`. Локальный `docker run` health — 200 через `host.docker.internal`
- [ ] `ci.yml`: Postgres 16, Temurin 21, `mvn -B -ntp verify`. Без deploy-джобы
- [ ] Локальный health контейнера — 200. Локальный `env` — 404. В README есть команда `docker run` и прогон Actions. Без публичного хоста
- [ ] `CHANGELOG.md` перечисляет Rating 2 и «только исправления багов». Без новых эндпоинтов после того, как локальный health заработал
- [ ] `mvn -q verify` зелёный. Счётчики лабораторной 3 и статусы лабораторной 4 по-прежнему в силе. Нет `target/` в git

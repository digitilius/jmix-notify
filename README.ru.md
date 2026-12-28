# jmix-notify

[English version](README.md)

Открытый предметно-независимый аддон уведомлений для **Jmix 3.x** (Java 21, Spring Boot 4.0) с конвейером **событие → шаблон FreeMarker → подключаемые каналы**.

## Возможности

- **Транзакционный outbox и асинхронная доставка после коммита** — вызывайте `NotificationPublisher.publish(...)` прямо внутри бизнес-транзакции. При откате транзакции записи доставки и уведомления в ящике не сохраняются и ничего не отправляется. После коммита фоновый воркер доставляет сообщения асинхронно.
- **Шаблоны Apache FreeMarker** — поддержка плейсхолдеров (`${taskTitle}`), условий (`<#if ...>`) и фолбэков по каналу и локали. При отсутствии обязательного параметра рендер падает сразу, чтобы в каналы не уходили битые сообщения.
- **Идемпотентность, повторы и ретеншн** — повторные отправки по ключу `(idempotencyKey, recipientId, channelId)` пропускаются; временные сбои повторяются с экспоненциальной паузой, устойчивые ошибки (например, HTTP 403) завершаются сразу; автоматическая очистка старых записей (по умолчанию 30 дней).
- **Встроенный ящик уведомлений (in-app)** — персистентные Jmix-сущности, строгая изоляция тенантов, счётчик непрочитанных, отметка «прочитано», опциональный REST-контроллер и SPI `InAppNotificationListener` для живых обновлений в браузере (например, через `jmix-sse`) без жёсткой зависимости.
- **Тихие часы и подписки пользователя** — отключение отдельных каналов по типам событий (если тип это разрешает) и тихие часы с учётом часового пояса: внешние каналы откладываются до конца интервала, а уведомление в приложении появляется сразу.
- **Расширяемый SPI `NotificationChannel` и 4 встроенных внешних канала**:
  - `in-app` — встроенный ящик в приложении
  - `max` — клиент VK Max Bot API + одноразовые ссылки привязки (`https://max.ru/<bot>?start=<token>`) + вебхук с обязательной проверкой заголовка `X-Max-Bot-Api-Secret`
  - `telegram` — клиент Telegram Bot API (`sendMessage`)
  - `email` — опциональный адаптер Spring `JavaMailSender` (активируется только при наличии `spring-boot-starter-mail` и включённом свойстве)
  - `slack` — Slack Bot API (`chat.postMessage`) и Slack Incoming Webhook

## Требования

- Jmix **3.1.x** (проверено на 3.1.1)
- Java **21**
- Spring Boot **4.0** (стек сервлетов / Spring MVC)

## Установка

Подключите стартер в вашем Jmix-приложении:

```groovy
dependencies {
    implementation 'com.digitilius:jmix-notify-starter:0.1.0'
}
```

Подключите Liquibase-чейнджлог аддона в мастер-чейнджлог приложения:

```xml
<include file="/com/digitilius/jmixnotify/liquibase/changelog.xml"/>
```

## Быстрый старт

### 1. Объявите типы событий и шаблоны

```java
@Configuration
public class NotificationSetup {

    @Bean
    NotificationEventType taskAssignedEventType() {
        return NotificationEventType.of(
                "task.assigned",
                List.of("in-app", "max", "telegram", "email", "slack"),
                true);
    }

    @Bean
    NotificationTemplate taskAssignedTemplate() {
        return NotificationTemplate.of(
                "task.assigned",
                NotificationTemplate.ANY_CHANNEL,
                "Задача ${taskCode}",
                "Здравствуйте, ${assignee}! Проверьте ${summary}.");
    }
}
```

### 2. Опубликуйте событие внутри транзакции

```java
@Transactional
public void assignTask(String tenantId, String userId, String taskCode, String summary) {
    // ... обновление доменных сущностей ...

    notificationPublisher.publish(NotificationRequest.builder("task.assigned")
            .tenantId(tenantId)
            .targetRecipient(userId)
            .payload(Map.of(
                    "taskCode", taskCode,
                    "assignee", userId,
                    "summary", summary))
            .actionUrl("/tasks/" + taskCode)
            .idempotencyKey("task-assigned:" + taskCode + ":" + userId)
            .build());
}
```

## Настройки (`application.properties`)

| Свойство | По умолчанию | Описание |
| --- | --- | --- |
| `jmix.notify.worker.enabled` | `true` | Включить фоновый воркер доставки |
| `jmix.notify.worker.poll-interval` | `PT5S` | Интервал опроса очереди повторов и новых доставок |
| `jmix.notify.worker.batch-size` | `50` | Максимум доставок за один проход |
| `jmix.notify.retry.max-attempts` | `5` | Максимум попыток при временных ошибках |
| `jmix.notify.retry.initial-delay` | `PT1M` | Начальная пауза экспоненциального бэкоффа |
| `jmix.notify.retry.max-delay` | `PT2H` | Верхний предел паузы между повторами |
| `jmix.notify.retention.days` | `30` | Срок хранения записей доставки и ящика (в днях) |
| `jmix.notify.retention.cleanup-enabled` | `true` | Включить плановую очистку старых записей |
| `jmix.notify.inbox.rest-enabled` | `true` | Включить REST-контроллер ящика уведомлений |
| `jmix.notify.inbox.rest-path` | `/jmix-notify/inbox` | Базовый путь REST-эндпоинтов ящика |
| `jmix.notify.max.enabled` | `false` | Включить канал VK Max Bot API и вебхук |
| `jmix.notify.max.base-url` | `https://platform-api2.max.ru` | Базовый URL Max Bot API |
| `jmix.notify.max.bot-token` | `""` | Токен бота Max (передаётся в заголовке `Authorization`) |
| `jmix.notify.max.bot-username` | `""` | Имя бота для формирования ссылки `https://max.ru/<bot>?start=<token>` |
| `jmix.notify.max.webhook-path` | `/jmix-notify/webhooks/max` | Путь вебхука Max Bot API |
| `jmix.notify.max.webhook-secret` | `""` | **Обязательный** секрет вебхука (заголовок `X-Max-Bot-Api-Secret`) |
| `jmix.notify.max.link-token-ttl` | `PT30M` | Срок действия одноразового токена привязки Max |
| `jmix.notify.telegram.enabled` | `false` | Включить канал Telegram Bot API |
| `jmix.notify.telegram.base-url` | `https://api.telegram.org` | Базовый URL Telegram Bot API |
| `jmix.notify.telegram.bot-token` | `""` | Токен Telegram-бота |
| `jmix.notify.telegram.parse-mode` | `""` | Опциональный `parse_mode` (`HTML`, `MarkdownV2`) |
| `jmix.notify.email.enabled` | `false` | Включить Email-канал (требует `spring-boot-starter-mail` и `JavaMailSender`) |
| `jmix.notify.email.from` | `""` | Адрес отправителя по умолчанию |
| `jmix.notify.email.default-subject` | `Notification` | Тема письма по умолчанию, если у шаблона нет заголовка |
| `jmix.notify.slack.enabled` | `false` | Включить канал Slack |
| `jmix.notify.slack.bot-token` | `""` | Токен Slack-бота (`xoxb-...`), передаётся как `Authorization: Bearer ...` в `chat.postMessage` |
| `jmix.notify.slack.webhook-url` | `""` | Резервный URL Slack Incoming Webhook |
| `jmix.notify.slack.default-channel` | `""` | Резервный ID беседы или пользователя Slack (`C...`, `G...`, `D...`, `U...`) для bot token, если у получателя нет адреса Slack |
| `jmix.notify.slack.api-base-url` | `https://slack.com/api` | Базовый URL Slack Web API |
| `jmix.notify.slack.connect-timeout` | `PT10S` | Таймаут HTTP-подключения к Slack |
| `jmix.notify.slack.read-timeout` | `PT10S` | Таймаут ожидания HTTP-ответа Slack |

## Расширение через SPI

- **Свой канал доставки**: зарегистрируйте Spring-бин, реализующий `NotificationChannel`.
- **Живые обновления в браузере (например, через `jmix-sse`)**: реализуйте `InAppNotificationListener` в хост-приложении — `jmix-notify` не имеет зависимости от `jmix-sse`.
- **Интеграция с пользователями и тенантами**: реализуйте `NotificationHostSpi` (текущий пользователь, права просмотра, базовый URL ссылок) и `NotificationRecipientResolver` (разрешение получателей по ролям/группам/доменным объектам).

## Настройка каналов

- **Slack**: включите `jmix.notify.slack.enabled=true`. Канал поддерживает два режима доставки:
  - **Bot API** (`chat.postMessage`): задайте `jmix.notify.slack.bot-token` и привяжите ID беседы или пользователя Slack (`C...`, `G...`, `D...`, `U...`) через `NotificationPreferenceService.bindChannel(tenantId, userId, "slack", slackId)` (или передайте его inline через `NotificationRecipient.channelAddresses()`). Если у получателя нет адреса Slack, используется `jmix.notify.slack.default-channel`. При ошибке Slack отвечает HTTP 200 с `{"ok": false, "error": "..."}`: `ratelimited`, `service_unavailable`, `internal_error`, HTTP 429, HTTP 5xx и сетевые ошибки повторяются; `channel_not_found`, `invalid_auth`, `not_in_channel`, `is_archived`, `account_inactive` завершаются без повтора.
  - **Incoming Webhook**: привяжите URL вебхука (`http://` или `https://`) как адрес Slack получателя либо задайте `jmix.notify.slack.webhook-url` как резервный адрес, когда bot token не используется. Вебхук всегда отправляет сообщение в канал, выбранный при его создании. HTTP 2xx — успех, HTTP 429, HTTP 5xx и сетевые ошибки повторяются, остальные HTTP 4xx завершаются без повтора.

## Демо-приложение

См. **[digitilius/jmix-addons-demo](https://github.com/digitilius/jmix-addons-demo)** — готовое демонстрационное приложение на базе Jmix 3.1.1 Petclinic, объединяющее `jmix-notify` (все 5 каналов: In-app, Email/Mailpit, Telegram, Slack, Max), `jmix-sse` и `digitilius-llm-connection`.

## Сборка из исходников

```bash
./gradlew clean build
```

## Лицензия

Apache License, Version 2.0. См. [LICENSE](LICENSE) и [NOTICE](NOTICE).

## Отказ от ответственности

Jmix является товарным знаком Haulmont. Данный проект является независимым open-source аддоном от Digitilius и не аффилирован с Haulmont.

# jmix-notify

[Русская версия](README.ru.md)

Open-source, domain-agnostic notification add-on for **Jmix 3.x** (Java 21, Spring Boot 4.0) implementing an **event → FreeMarker template → pluggable channels** pipeline.

## Highlights

- **Transactional outbox & post-commit async delivery** — call `NotificationPublisher.publish(...)` inside your business transaction. If the transaction rolls back, no delivery or inbox record is persisted and nothing is sent. On commit, an asynchronous worker dispatches due deliveries.
- **Apache FreeMarker templates** — supports placeholders (`${taskTitle}`), conditionals (`<#if ...>`), and locale/channel fallback. Missing required parameters fail fast so incomplete messages are never sent blindly.
- **Idempotency, retries & retention** — duplicate `(idempotencyKey, recipientId, channelId)` deliveries are skipped; transient failures retry with exponential backoff while permanent errors (e.g. HTTP 403) terminate immediately; configurable retention cleanup (default 30 days).
- **In-app notification inbox** — persistent Jmix entities, strict tenant isolation, unread counter, mark-as-read API, optional REST controller, and an optional `InAppNotificationListener` SPI so you can push live updates (for example via `jmix-sse`) with zero hard dependency.
- **Quiet hours & user preferences** — per-user channel opt-out (for event types that permit it) and timezone-aware quiet hours that defer external channels until the window ends while keeping in-app notifications immediate.
- **Pluggable `NotificationChannel` SPI + 4 built-in external channels**:
  - `in-app` — persistent in-app inbox
  - `max` — VK Max Bot API client + opaque one-time account linking (`https://max.ru/<bot>?start=<token>`) + webhook endpoint with mandatory `X-Max-Bot-Api-Secret` verification
  - `telegram` — Telegram Bot API (`sendMessage`) client
  - `email` — optional Spring `JavaMailSender` adapter (activates only when `spring-boot-starter-mail` is on the classpath and enabled)
  - `slack` — Slack Bot API (`chat.postMessage`) and Slack Incoming Webhook

## Requirements

- Jmix **3.1.x** (tested with 3.1.1)
- Java **21**
- Spring Boot **4.0** (Servlet / Spring MVC stack)

## Installation

Add the starter dependency to your Jmix application:

```groovy
dependencies {
    implementation 'com.digitilius:jmix-notify-starter:0.1.0'
}
```

Include the add-on Liquibase changelog in your application's master changelog:

```xml
<include file="/com/digitilius/jmixnotify/liquibase/changelog.xml"/>
```

## Quick Start

### 1. Declare event types and templates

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
                "Task ${taskCode}",
                "Hello ${assignee}, please review ${summary}.");
    }
}
```

### 2. Publish an event inside a transaction

```java
@Transactional
public void assignTask(String tenantId, String userId, String taskCode, String summary) {
    // ... update domain entities ...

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

## Configuration Properties

| Property | Default | Description |
| --- | --- | --- |
| `jmix.notify.worker.enabled` | `true` | Enable background post-commit & polling delivery worker |
| `jmix.notify.worker.poll-interval` | `PT5S` | Polling interval for due retries and pending deliveries |
| `jmix.notify.worker.batch-size` | `50` | Max deliveries processed per batch |
| `jmix.notify.retry.max-attempts` | `5` | Maximum delivery attempts for retryable failures |
| `jmix.notify.retry.initial-delay` | `PT1M` | Initial exponential backoff delay |
| `jmix.notify.retry.max-delay` | `PT2H` | Maximum backoff delay cap |
| `jmix.notify.retention.days` | `30` | Retention window in days for deliveries and inbox items |
| `jmix.notify.retention.cleanup-enabled` | `true` | Enable scheduled retention cleanup |
| `jmix.notify.inbox.rest-enabled` | `true` | Expose the lightweight inbox REST controller |
| `jmix.notify.inbox.rest-path` | `/jmix-notify/inbox` | Base path for inbox REST endpoints |
| `jmix.notify.max.enabled` | `false` | Enable VK Max Bot API channel and webhook |
| `jmix.notify.max.base-url` | `https://platform-api2.max.ru` | Max Bot API base URL |
| `jmix.notify.max.bot-token` | `""` | Max Bot API token sent in `Authorization` header |
| `jmix.notify.max.bot-username` | `""` | Bot username used to build `https://max.ru/<bot>?start=<token>` |
| `jmix.notify.max.webhook-path` | `/jmix-notify/webhooks/max` | Path for incoming Max Bot API webhooks |
| `jmix.notify.max.webhook-secret` | `""` | **Required** shared secret verified via `X-Max-Bot-Api-Secret` |
| `jmix.notify.max.link-token-ttl` | `PT30M` | Lifetime of one-time Max account-linking tokens |
| `jmix.notify.telegram.enabled` | `false` | Enable Telegram Bot API channel |
| `jmix.notify.telegram.base-url` | `https://api.telegram.org` | Telegram Bot API base URL |
| `jmix.notify.telegram.bot-token` | `""` | Telegram bot token |
| `jmix.notify.telegram.parse-mode` | `""` | Optional Telegram `parse_mode` (e.g. `HTML`, `MarkdownV2`) |
| `jmix.notify.email.enabled` | `false` | Enable Email channel (requires `spring-boot-starter-mail` + `JavaMailSender`) |
| `jmix.notify.email.from` | `""` | Default sender email address |
| `jmix.notify.email.default-subject` | `Notification` | Fallback email subject when template title is empty |
| `jmix.notify.slack.enabled` | `false` | Enable Slack channel |
| `jmix.notify.slack.bot-token` | `""` | Slack bot token (`xoxb-...`) sent as `Authorization: Bearer ...` to `chat.postMessage` |
| `jmix.notify.slack.webhook-url` | `""` | Fallback Slack Incoming Webhook URL |
| `jmix.notify.slack.default-channel` | `""` | Fallback Slack conversation or user ID (`C...`, `G...`, `D...`, `U...`) used with the bot token when the recipient has no Slack address |
| `jmix.notify.slack.api-base-url` | `https://slack.com/api` | Slack Web API base URL |
| `jmix.notify.slack.connect-timeout` | `PT10S` | HTTP connect timeout for Slack requests |
| `jmix.notify.slack.read-timeout` | `PT10S` | HTTP response timeout for Slack requests |

## Extending via SPI

### Custom Delivery Channel

Register any Spring bean implementing `NotificationChannel`:

```java
@Component
public class SmsNotificationChannel implements NotificationChannel {
    @Override
    public String getChannelId() {
        return "sms";
    }

    @Override
    public ChannelDeliveryResult send(RenderedNotification notification, String recipientAddress) {
        // send message and return Sent / RetryableFailure / PermanentFailure
        return ChannelDeliveryResult.sent("sms-1");
    }
}
```

### Optional Live Updates Hook (e.g. with `jmix-sse`)

`jmix-notify` has **no dependency** on `jmix-sse`. To push live inbox badge updates to open browsers, implement `InAppNotificationListener` in your host application:

```java
@Component
public class SseInboxBridge implements InAppNotificationListener {
    @Override
    public void onInboxItemCreated(InboxItemView item) {
        // Publish a lightweight SSE event for item.recipientId() in item.tenantId()
    }
}
```

### Host SPI & Recipient Resolution

- Implement `NotificationHostSpi` to supply `currentActor()`, `canView(...)`, and `baseActionUrl(tenantId)`.
- Implement `NotificationRecipientResolver` to resolve roles, groups, or domain objects into concrete `NotificationRecipient` instances.

## Channel Setup Notes

- **Max**: Enable `jmix.notify.max.enabled=true`, configure `bot-token`, `bot-username`, and `webhook-secret`. Call `MaxAccountLinkingService.createLinkOffer(tenantId, userId)` to generate a single-use deep link. Incoming `bot_started` updates bind the user's Max `user_id`; `bot_stopped` deactivates the binding. Requests missing or mismatching `X-Max-Bot-Api-Secret` are always rejected with `401 Unauthorized`.
- **Telegram**: Enable `jmix.notify.telegram.enabled=true`, configure `bot-token`, and store user chat IDs via `NotificationPreferenceService.bindChannel(tenantId, userId, "telegram", chatId)` (or pass them inline via `NotificationRecipient.channelAddresses()`).
- **Email**: Add `spring-boot-starter-mail` to your host application, configure Spring Mail properties, set `jmix.notify.email.enabled=true` and `jmix.notify.email.from`, and bind user email addresses under channel `"email"`.
- **Slack**: Enable `jmix.notify.slack.enabled=true`. The channel supports two delivery modes:
  - **Bot API** (`chat.postMessage`): set `jmix.notify.slack.bot-token` and bind the recipient's Slack conversation or user ID (`C...`, `G...`, `D...`, `U...`) via `NotificationPreferenceService.bindChannel(tenantId, userId, "slack", slackId)` (or pass it inline via `NotificationRecipient.channelAddresses()`). If the recipient has no Slack address, `jmix.notify.slack.default-channel` is used. Slack answers HTTP 200 with `{"ok": false, "error": "..."}` on failure: `ratelimited`, `service_unavailable`, `internal_error`, HTTP 429, HTTP 5xx, and network errors are retried; errors such as `channel_not_found`, `invalid_auth`, `not_in_channel`, `is_archived`, and `account_inactive` fail permanently. Posting to a user ID opens a direct message, which requires the `chat:write` scope (and `im:write` when the conversation must be opened).
  - **Incoming Webhook**: bind an `http://` or `https://` webhook URL as the recipient's Slack address, or set `jmix.notify.slack.webhook-url` as the fallback when no bot token is used. A webhook URL always posts to the channel chosen when the webhook was created. HTTP 2xx is success, HTTP 429, HTTP 5xx, and network errors are retried, and other HTTP 4xx responses fail permanently.

## Demo Application

See **[digitilius/jmix-addons-demo](https://github.com/digitilius/jmix-addons-demo)** — a complete Jmix 3.1.1 Petclinic showcase integrating `jmix-notify` (all 5 channels: In-app, Email/Mailpit, Telegram, Slack, Max), `jmix-sse`, and `digitilius-llm-connection` together in one runnable application.

## Building from Source

```bash
./gradlew clean build
```

## License

Apache License, Version 2.0. See [LICENSE](LICENSE) and [NOTICE](NOTICE).

## Disclaimer

Jmix is a trademark of Haulmont. This project is an independent open-source add-on developed by Digitilius and is not affiliated with or endorsed by Haulmont.

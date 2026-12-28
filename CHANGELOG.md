# Changelog

All notable changes to this project will be documented in this file.

## [0.1.0] - 2026-12-28

### Added
- Multi-module Jmix 3.1.x add-on (`com.digitilius:jmix-notify` and `com.digitilius:jmix-notify-starter`) for Java 21 / Spring Boot 4.0.
- Domain-agnostic `event -> FreeMarker template -> channels` pipeline with transactional outbox persistence, post-commit asynchronous dispatch, idempotency deduplication, exponential backoff retries, quiet hours, and configurable 30-day retention cleanup.
- Persistent Jmix entities (`NotifyInboxItem`, `NotifyDelivery`, `NotifyChannelBinding`, `NotifyUserPreference`, `NotifyQuietHours`, `NotifyLinkToken`) with Liquibase changelog.
- Built-in in-app notification inbox service, optional REST controller, and `InAppNotificationListener` SPI for optional live updates (for example via `jmix-sse`) without any compile-time coupling.
- Built-in pluggable channels: `in-app`, `max` (VK Max Bot API + one-time account linking + secret-verified webhook), `telegram` (Telegram Bot API), `email` (optional Spring `JavaMailSender` adapter), and `slack` (Slack Bot API `chat.postMessage` and Incoming Webhook, properties `jmix.notify.slack.*`).

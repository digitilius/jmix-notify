# jmix-notify

Общий Jmix-аддон уведомлений: приложение-хозяин публикует внутреннее событие, аддон собирает из него сообщение по шаблону и доставляет по подключаемым каналам (конвейер: событие → шаблон → каналы). Первый внешний канал — Max, остальные позже. Платформа: Jmix 3.0.x, Java 21, Spring Boot 4.

Публикуется Maven-артефактом в GitHub Packages организации `digitilius`; хозяин зависит от фиксированной версии. В первый срез Editorial Lab не входит.

Дизайн и бриф: [digitilius/editorial-lab](https://github.com/digitilius/editorial-lab), [бриф аддона jmix-notify](https://github.com/digitilius/editorial-lab/blob/main/docs/architecture/addons/jmix-notify.md).

Лицензия: Apache 2.0.

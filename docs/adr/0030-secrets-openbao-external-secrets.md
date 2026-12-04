---
status: accepted
date: 2026-12-04
decision-makers: Dmitry
scope: платформа, 21, секреты сервисов
---

# ADR-0030: Секреты — OpenBao как хранилище, External Secrets как доставка, ни одного секрета в Git

## Контекст и проблема

До 21 секреты лежали в Git открытым текстом (client secrets OAuth2 в 07, пароль Debezium в 15), причём client
secrets 07 — в двух местах: Secret приложения и импорт realm Keycloak. Вопрос: где хранить секреты, как они
попадают в поды и в Keycloak, как их менять.

## Движущие факторы

- Ни одного секрета в Git, в логах скриптов и в выводе CI.
- Один источник правды для приложения и для Keycloak.
- Ротация без коммита и без простоя.
- То же хранилище — для ключа подписи (ADR-0029).

## Рассмотренные варианты

- Sealed Secrets (зашифрованные Secret в Git).
- SOPS (+ age/KMS) с расшифровкой при деплое.
- **OpenBao + External Secrets Operator.**
- Vault Agent Injector / CSI driver (секрет прямо в под).

## Решение

**OpenBao** (форк Vault под MPL; один сервер на Raft, не dev-режим) хранит `secret/hephaestus-21/oauth2` и
`…/users` (случайные значения, создаёт `scripts/openbao-init.sh`) и ключ Transit `cosign-21`. **External Secrets**
входит через Kubernetes auth (ServiceAccount → роль `openbao-reader-21`, только чтение своих путей) и раз в 15 с
синхронизирует Secret `oauth2-clients` (env Gateway и Ordering) и `realm-21-secrets` (placeholders
`KeycloakRealmImport`). Init/unseal — скрипт; ключ распечатки и root token в Secret — учебное упрощение.

### Последствия

- Хорошо: в Git только ссылки (`manifests-check.sh` проверяет: ни одного `Secret`, в realm — только placeholders);
  проверка `no-secrets-in-output.sh` по логам e2e и CI.
- Хорошо: ротация — запись в OpenBao и Keycloak, Secret обновился через 9 с, Ordering с новым секретом через 31 с,
  0 ошибок из 242 запросов (кэш сервисного токена).
- Плохо: хранилище — новый критичный компонент: запечатанный OpenBao после рестарта останавливает обновление
  секретов (не работу уже запущенных подов) и подпись образов.
- Плохо: поды читают env при старте — перезапуск после ротации отдельным шагом; Keycloak импортирует realm один
  раз — дальше Admin API.
- Плохо (учебное упрощение): ключ распечатки рядом с хранилищем. В бою — auto-unseal через KMS/HSM.

### Подтверждение

`scripts/e2e.sh` шаги 1–3 (Secret'ы принадлежат ExternalSecret, токен Ordering и вход alice с секретами из
OpenBao), `scripts/drill.sh 2` (ротация под нагрузкой), `manifests-check.sh`, `no-secrets-in-output.sh` в CI.

## Плюсы и минусы вариантов

### Sealed Secrets

- Хорошо: ничего, кроме контроллера; GitOps-дружелюбно.
- Плохо: ротация = коммит; ключ расшифровки в кластере; нет общего хранилища для других потребителей.

### SOPS

- Хорошо: зашифрованные файлы рядом с кодом, ключи в KMS.
- Плохо: расшифровка в пайплайне деплоя; ротация — тоже коммит.

### OpenBao + External Secrets

- Хорошо: хранилище с политиками и аудитом, ротация без коммита, тот же Transit для подписи.
- Плохо: распечатывание, ещё два компонента.

### Injector / CSI

- Хорошо: секрет не становится объектом Secret Kubernetes.
- Плохо: привязка подов к хранилищу; приложениям 07 нужны env — пришлось бы менять запуск.

## Дополнительно

ADR-0029 (ключ подписи в Transit). 15-cdc-debezium ссылается на 21 как на путь для своего пароля.

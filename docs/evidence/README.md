# Доказательства: снимки работающей системы

Снимок экрана легко подделать, поэтому здесь важен не сам снимок, а то, что его можно найти и повторить. Экраны снимает GitHub
Actions во время сквозного теста, не человек. В подписи под каждым — коммит, время и ссылка на прогон.

| Снимок | Что на нём | Прогон | Артефакт |
|---|---|---|---|
| `saga-dashboard` | сага заказа под нагрузкой, сбой доставки посередине | [11](../../.github/workflows/11-observability.yml) | `evidence-11` |
| `saga-trace` | один заказ через четыре сервиса и Kafka | 11 | `evidence-11` |
| `login-keycloak` | вход в магазин через Keycloak | [07](../../.github/workflows/07-security.yml) | `evidence-07` |
| `argocd-applications-N` | все приложения платформы в Argo CD | [12](../../.github/workflows/12-scaling-operations.yml) | `evidence-12-argocd` |
| `peak-scaling` | распродажа: KEDA добавляет поды и убирает их | 12 | `evidence-12-peak` |
| `canary-requests` | хороший и плохой выпуск: кто отвечал и какими кодами | [20](../../.github/workflows/20-progressive-delivery.yml) | `evidence-20` |
| `portal-catalog`, `portal-component` | каталог сервисов в Backstage | [27](../../.github/workflows/27-backstage.yml) | `evidence-27` |

Где взять: страница прогона, раздел Artifacts. GitHub хранит артефакты ограниченное время, поэтому выбранные снимки кладут в эту
папку вместе с `evidence.json`. Снимок не может сломать тест: шаг съёмки помечен `continue-on-error`.

Устройство: общая камера — `scripts/lib.mjs`, на каждый экран свой короткий сценарий рядом, в CI их запускает действие
[`evidence`](../../.github/actions/evidence/action.yml).

## Повторить у себя

```bash
11-observability/scripts/stack-up.sh
docs/evidence/scripts/traffic.sh 180
npm ci --prefix docs/evidence/scripts
node docs/evidence/scripts/saga.mjs evidence
```

Поток заказов — сценарий: около двух заказов в секунду, часть заведомо отклоняется, а в средней трети доставка отказывает одной
покупательнице. Перед потоком сценарий пополняет склад и кредит, иначе 25 молотов кончились бы за минуту.

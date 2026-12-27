# Доказательства: снимки работающей системы

Снимок экрана легко подделать, поэтому здесь важен не сам снимок, а то, что его можно найти и повторить. Экраны снимает GitHub
Actions во время сквозного теста, не человек. В подписи под каждым — коммит, время и ссылка на прогон.

Снимки ниже — из прогонов PR #135, коммит `9db59017`. Те же сведения для программ — в [evidence.json](evidence.json).

| Снимок | Что на нём | Прогон |
|---|---|---|
| [saga-dashboard](saga-dashboard.png) | сага заказа под нагрузкой; посередине доставка отказывает одной покупательнице | [11](https://github.com/cucumber405d/hephaestus/actions/runs/52173264728) |
| [saga-trace](saga-trace.png) | один заказ через четыре сервиса и Kafka: 37 спанов, 146 мс | [11](https://github.com/cucumber405d/hephaestus/actions/runs/52173264728) |
| [login-keycloak](login-keycloak.png) | магазин отправил браузер на вход в Keycloak | [07](https://github.com/cucumber405d/hephaestus/actions/runs/52173264690) |
| [argocd-applications-1](argocd-applications-1.png), [-2](argocd-applications-2.png) | 17 приложений платформы, все `Synced` и `Healthy` | [12](https://github.com/cucumber405d/hephaestus/actions/runs/52173264619) |
| [peak-scaling](peak-scaling.png) | распродажа: до 480 заказов в минуту, Ordering вырос с одного пода до пяти | [12](https://github.com/cucumber405d/hephaestus/actions/runs/52173264619) |
| [canary-requests](canary-requests.png) | хороший выпуск 10, 30, 60 %; плохой выпуск, который откатил сам анализ | [20](https://github.com/cucumber405d/hephaestus/actions/runs/52173264685) |

Снимка портала Backstage (27) пока нет: в этом прогоне съёмка не дождалась списка сервисов.

## Проверить самому

Откройте прогон из таблицы: коммит и время на странице совпадают с подписью под снимком. Внизу страницы, в разделе Artifacts,
лежит тот же снимок (`evidence-07`, `-11`, `-12-argocd`, `-12-peak`, `-20`) с контрольной суммой GitHub. Артефакты GitHub хранит
ограниченное время, поэтому выбранные снимки лежат и здесь. Снимок не может сломать тест: шаг съёмки помечен
`continue-on-error`.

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

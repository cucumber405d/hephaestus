# Рисунки к книге: 30 сцен

Описания для модели, которая рисует. Все сцены происходят в одном мире — в мастерской Гефеста, поэтому герои, стиль и цвета общие.
У каждого рисунка есть имя файла, по нему его и узнают. Номер в имени — порядок в книге.

## Как рисовать

1. *Начать с листа героев* (запрос ниже). Он не входит в число рисунков: это образец, чтобы лица не менялись от сцены к сцене.
2. *Нарисовать `01`* и довести до вида, который нравится. Дальше прикладывать лист героев и `01` к каждому запросу как образец.
3. *Один запрос — один рисунок.* Каждый запрос полный: стиль и герои в нём повторены, модель может не помнить прошлых.
4. *Сверить* со строкой «Проверить». Если не сошлось, просить исправить одно место, а не рисовать заново.
5. *Сохранить* в PNG, 1536 × 1024 или больше, под именем из заголовка.

Запросы на английском: рисующие модели понимают его точнее. Описание по-русски говорит то же самое, по нему удобно спорить о сцене.
Букв и цифр на рисунках нет намеренно: модели пишут их с ошибками, а книгу ещё переводить на немецкий и английский.

## Герои

| Герой | Что он значит в книге |
|---|---|
| Гефест | мастер и архитектор мастерской |
| Новичок | читатель: опытный человек в незнакомой мастерской |
| Мнемосина | база данных: помнит всё |
| Гермес | сообщения и события |
| Афина | архитектура и проверка |
| Управляющий | Kubernetes: следит, чтобы было как велено |
| Треножники | поды: рабочие копии программы |
| Золотая помощница | ИИ-модель |
| Цербер | проверка на входе |
| Аргус | наблюдаемость |

**Запрос для листа героев** — `00-character-sheet`

```text
Hand-painted book illustration, dark ink outlines with gouache and light watercolour washes. Limited palette: deep slate blue (#2b3a4a), ember orange (#e8742a), golden yellow (#f6b23c), warm parchment white; signal red or green only where the scene asks for it. Light parchment background that fades to plain paper at the edges, no frame. One clear action in the centre, strong simple silhouettes, few background details, readable at 10 cm width and in greyscale. Warm, calm, slightly humorous mood. A timeless workshop world inspired by ancient Greece, with bronze and gold automata. Landscape format 3:2.

A character reference sheet on plain parchment: ten separate full-body figures in two rows, standing, front view, same scale where possible, clearly spaced, no scene.

Characters: HEPHAESTUS, the master smith: broad-shouldered man of about sixty, short dark beard streaked with grey, soot on his cheeks, kind tired eyes, rolled linen sleeves, long brown leather apron, a bronze brace on his right leg; he leans on a long-handled hammer when he stands. THE NEWCOMER: calm clean-shaven man of about forty-five with round spectacles, slate-blue tunic, a worn leather satchel with rolled drawings; curious, never foolish. MNEMOSYNE THE SCRIBE: woman of about seventy, silver hair in one long braid, deep blue robe, ink-stained fingers, very straight back. HERMES THE MESSENGER: slim young man, short curly hair, golden-yellow scarf, small wings on his sandals, a letter bag across his chest. ATHENA THE ARCHITECT: tall woman of about forty, dark hair pinned up, plain white and slate-blue dress, a pair of bronze compasses in her belt, a small owl on her shoulder. THE STEWARD: a tall friendly bronze automaton with a lantern in one hand and a ring of keys at its belt, smooth oval face with two glowing amber eyes. GOLDEN TRIPODS: knee-high three-legged golden automata on tiny wheels, each with a small round furnace for a belly; they are identical and move by themselves. THE GOLDEN MAIDEN: a graceful golden automaton shaped like a young woman in a simple long dress, visible fine seams at the joints, polite attentive face. CERBERUS: a big three-headed black guard dog with a bronze collar, serious but good-natured. ARGUS THE WATCHMAN: lean old man in a slate-blue cloak embroidered with many open golden eyes, a small brass spyglass in his hand.

No text, letters, numbers, runes that look like writing, logos or watermarks anywhere; tablets and scrolls carry only simple marks or small pictures. No computers, screens, cables or modern clothes. No gore, no nudity. All characters are original designs and must not resemble characters from any film, comic or game.
```

## Список

| Рисунок | О чём | Глава |
|---|---|---|
| [`01-hephaestus-forging-iron`](#01-hephaestus-forging-iron) | Гефест куёт железо | обложка, 0.1 «О книге» |
| [`02-desired-state-drawing-and-lamp`](#02-desired-state-drawing-and-lamp) | Как нарисовано, так и должно быть | 0.5 «Пять идей» |
| [`03-event-storming-orange-notes`](#03-event-storming-orange-notes) | Оранжевые листочки на стене | 1.1–1.3: задача, предметная область, требования |
| [`04-architecture-map-athena`](#04-architecture-map-athena) | Карта, которой можно верить | 2.1–2.3: архитектура как код, решения, границы |
| [`05-monolith-or-street-of-workshops`](#05-monolith-or-street-of-workshops) | Один большой цех или улица мастерских | 2.4 «Стили» |
| [`06-contract-matching-halves`](#06-contract-matching-halves) | Две половины одной пластины | 2.5 «API и контракты» |
| [`07-database-scribe-ledger`](#07-database-scribe-ledger) | Мнемосина записывает в книгу | 2.6 «Данные» |
| [`08-threat-model-six-thieves`](#08-threat-model-six-thieves) | Шесть незваных гостей | 2.7 «Безопасность на этапе дизайна» |
| [`09-sbom-parts-with-origin`](#09-sbom-parts-with-origin) | Из чего это сделано | 3.2–3.3: зависимости, лицензии, SBOM |
| [`10-spring-tools-brought-to-bench`](#10-spring-tools-brought-to-bench) | Инструменты приносят сами | 4.2 «Сервис на Spring Boot» |
| [`11-call-or-letter`](#11-call-or-letter) | Окликнуть или написать | 4.3 «Взаимодействие сервисов» |
| [`12-kafka-ship-journal`](#12-kafka-ship-journal) | Судовой журнал, который читают все | 4.3.6–4.3.12: Kafka |
| [`13-circuit-breaker-sluice-gate`](#13-circuit-breaker-sluice-gate) | Закрыть одну заслонку | 4.4 «Надёжность» |
| [`14-saga-steps-back`](#14-saga-steps-back) | Два шага вперёд и два назад | 4.4.8 «Сага» |
| [`15-oauth-inn-key`](#15-oauth-inn-key) | Ключ от одной комнаты | 4.6 «Безопасность приложения» |
| [`16-testing-red-and-green-fire`](#16-testing-red-and-green-fire) | Красный огонь и зелёный | 4.8–4.9: тесты и качество |
| [`17-ai-golden-maiden`](#17-ai-golden-maiden) | Помощница советует, решает человек | 4.11 «ИИ в сервисе» |
| [`18-ci-small-pieces-every-hour`](#18-ci-small-pieces-every-hour) | Собирать каждый час | 5.1 «CI на GitHub Actions» |
| [`19-container-same-chest-everywhere`](#19-container-same-chest-everywhere) | Один и тот же сундук | 5.2 «Образы», 3.1 Docker |
| [`20-signed-seal-cerberus-gate`](#20-signed-seal-cerberus-gate) | Печать у ворот | 5.3 «Цепочка поставок» |
| [`21-gitops-argo-harbour`](#21-gitops-argo-harbour) | Гавань по чертежу | 5.6 «GitOps: Argo CD», 5.5 «Инфраструктура как код» |
| [`22-canary-on-new-bridge`](#22-canary-on-new-bridge) | Сначала один путник | 5.7 «Стратегии выкатки» |
| [`23-kubernetes-steward-and-tripods`](#23-kubernetes-steward-and-tripods) | Управляющий большого дома | 6.1 «Платформа: Kubernetes» |
| [`24-autoscaling-more-forges-open`](#24-autoscaling-more-forges-open) | Открыть ещё горны | 6.2 «Масштабирование» |
| [`25-secrets-vault`](#25-secrets-vault) | Сейф, который записывает всех | 6.3 «Секреты и сертификаты» |
| [`26-backup-raised-from-copy`](#26-backup-raised-from-copy) | Копия, которую проверили | 6.4 «Резервное копирование» |
| [`27-observability-argus-tower`](#27-observability-argus-tower) | Аргус видит весь путь | 7.1–7.2: наблюдаемость, SLO |
| [`28-incident-one-commander`](#28-incident-one-commander) | Один командует и сам не тушит | 8.1–8.2: инциденты и разборы |
| [`29-chaos-monkey-drill`](#29-chaos-monkey-drill) | Обезьяна в мастерской, вторник, полдень | 8.3 «Учения и chaos engineering» |
| [`30-retrospective-around-embers`](#30-retrospective-around-embers) | Разговор у остывающего горна | часть 9: улучшение; конец книги |

## 01-hephaestus-forging-iron

**Гефест куёт железо.** Глава: обложка, 0.1 «О книге».

*Мысль.* Книга — это мастерская, в которую входит опытный человек, ещё не знающий здешних слов.

*Сцена.* Вечер в мастерской. Гефест поднял молот над раскалённой заготовкой, от наковальни летят искры. В дверях, на границе
холодного синего вечера и тёплого огня, стоит Новичок с сумкой чертежей. Он ещё не вошёл, но уже смотрит с интересом. На
стенах висят инструменты, в тени угадываются силуэты золотых треножников и бронзового управляющего: с ними читатель
познакомится позже.

*Что есть что:*

* огонь и наковальня — логотип и имя проекта;
* человек в дверях — читатель;
* силуэты в тени — темы следующих глав.

*Проверить:* взгляд сначала падает на молот и искры, потом на человека в дверях; силуэты в тени едва заметны.

*Подпись в книге:* Мастерская Гефеста. Войти можно, не зная ни одного здешнего слова.

```text
Hand-painted book illustration, dark ink outlines with gouache and light watercolour washes. Limited palette: deep slate blue (#2b3a4a), ember orange (#e8742a), golden yellow (#f6b23c), warm parchment white; signal red or green only where the scene asks for it. Light parchment background that fades to plain paper at the edges, no frame. One clear action in the centre, strong simple silhouettes, few background details, readable at 10 cm width and in greyscale. Warm, calm, slightly humorous mood. A timeless workshop world inspired by ancient Greece, with bronze and gold automata. Landscape format 3:2.

Characters: HEPHAESTUS, the master smith: broad-shouldered man of about sixty, short dark beard streaked with grey, soot on his cheeks, kind tired eyes, rolled linen sleeves, long brown leather apron, a bronze brace on his right leg; he leans on a long-handled hammer when he stands. THE NEWCOMER: calm clean-shaven man of about forty-five with round spectacles, slate-blue tunic, a worn leather satchel with rolled drawings; curious, never foolish. GOLDEN TRIPODS: knee-high three-legged golden automata on tiny wheels, each with a small round furnace for a belly; they are identical and move by themselves.

Scene: Evening inside a large forge. Hephaestus raises his hammer over a glowing iron bar on the anvil, sparks fly in an arc. In the open doorway, on the border between cold blue dusk and warm firelight, the Newcomer stands with one foot over the threshold, looking in with interest. Tools hang on the wall; in the shadows behind, faint silhouettes of three small golden tripods and one tall bronze automaton with a lantern.

No text, letters, numbers, runes that look like writing, logos or watermarks anywhere; tablets and scrolls carry only simple marks or small pictures. No computers, screens, cables or modern clothes. No gore, no nudity. All characters are original designs and must not resemble characters from any film, comic or game.
```

## 02-desired-state-drawing-and-lamp

**Как нарисовано, так и должно быть.** Глава: 0.5 «Пять идей».

*Мысль.* Желаемое состояние: описывают результат, а не шаги, и кто-то всё время сверяет его с жизнью.

*Сцена.* На стене висит рисунок: полка и на ней три горящие лампы. Под рисунком настоящая полка. Две лампы горят, третья
погасла, от фитиля идёт дымок. Управляющий одной рукой показывает на рисунок, а другой уже подносит к погасшей лампе огонёк.
Гефест сидит поодаль спиной к полке и спокойно пьёт из чаши: просить никого не пришлось.

*Что есть что:*

* рисунок на стене — манифест, желаемое состояние;
* полка с лампами — действительное состояние;
* погасшая лампа — сбой, расхождение;
* управляющий — контроллер, цикл согласования.

*Проверить:* на рисунке три лампы, на полке горят ровно две; видно, что рисунок и полка — одно и то же.

*Подпись в книге:* Записано: три лампы. Погасла одна — её зажгут, не спрашивая.

```text
Hand-painted book illustration, dark ink outlines with gouache and light watercolour washes. Limited palette: deep slate blue (#2b3a4a), ember orange (#e8742a), golden yellow (#f6b23c), warm parchment white; signal red or green only where the scene asks for it. Light parchment background that fades to plain paper at the edges, no frame. One clear action in the centre, strong simple silhouettes, few background details, readable at 10 cm width and in greyscale. Warm, calm, slightly humorous mood. A timeless workshop world inspired by ancient Greece, with bronze and gold automata. Landscape format 3:2.

Characters: HEPHAESTUS, the master smith: broad-shouldered man of about sixty, short dark beard streaked with grey, soot on his cheeks, kind tired eyes, rolled linen sleeves, long brown leather apron, a bronze brace on his right leg; he leans on a long-handled hammer when he stands. THE STEWARD: a tall friendly bronze automaton with a lantern in one hand and a ring of keys at its belt, smooth oval face with two glowing amber eyes.

Scene: On the wall hangs a simple drawing of a shelf with three burning oil lamps. Right below it is the real shelf: two lamps burn, the third has just gone out, a thin thread of smoke rises from its wick. The Steward points at the drawing with one hand and with the other already brings a small flame to the dead lamp. Hephaestus sits at a distance with his back to the shelf, calmly drinking from a cup: nobody had to ask.

No text, letters, numbers, runes that look like writing, logos or watermarks anywhere; tablets and scrolls carry only simple marks or small pictures. No computers, screens, cables or modern clothes. No gore, no nudity. All characters are original designs and must not resemble characters from any film, comic or game.
```

## 03-event-storming-orange-notes

**Оранжевые листочки на стене.** Глава: 1.1–1.3: задача, предметная область, требования.

*Мысль.* Сначала вместе выясняют, что происходит в деле. Спор — главная находка.

*Сцена.* Длинная светлая стена, на ней цепочка оранжевых листочков с простыми картинками: молот, монета, ящик, повозка. Перед
стеной Гефест, Мнемосина, кладовщик с ящиком и покупательница. Гефест и кладовщик одновременно показывают на один и тот же
листок и явно понимают его по-разному. Новичок между ними клеит рядом красный листок: здесь вопрос.

*Что есть что:*

* оранжевые листочки — доменные события;
* порядок слева направо — ход дела во времени;
* красный листок — вопрос, о который споткнулась бы программа.

*Проверить:* красный листок ровно один и сразу виден; люди спорят дружелюбно.

*Подпись в книге:* Два человека, один листок и два разных понимания. Лучше узнать об этом до того, как написан код.

```text
Hand-painted book illustration, dark ink outlines with gouache and light watercolour washes. Limited palette: deep slate blue (#2b3a4a), ember orange (#e8742a), golden yellow (#f6b23c), warm parchment white; signal red or green only where the scene asks for it. Light parchment background that fades to plain paper at the edges, no frame. One clear action in the centre, strong simple silhouettes, few background details, readable at 10 cm width and in greyscale. Warm, calm, slightly humorous mood. A timeless workshop world inspired by ancient Greece, with bronze and gold automata. Landscape format 3:2.

Characters: HEPHAESTUS, the master smith: broad-shouldered man of about sixty, short dark beard streaked with grey, soot on his cheeks, kind tired eyes, rolled linen sleeves, long brown leather apron, a bronze brace on his right leg; he leans on a long-handled hammer when he stands. THE NEWCOMER: calm clean-shaven man of about forty-five with round spectacles, slate-blue tunic, a worn leather satchel with rolled drawings; curious, never foolish. MNEMOSYNE THE SCRIBE: woman of about seventy, silver hair in one long braid, deep blue robe, ink-stained fingers, very straight back.

Scene: A long bright wall with a left-to-right chain of orange paper notes, each with one tiny picture: a hammer, a coin, a crate, a cart. In front of it stand Hephaestus, Mnemosyne, a stout storekeeper holding a crate and a woman customer with a basket. Hephaestus and the storekeeper point at the same note at the same moment and clearly mean different things. Between them the Newcomer calmly sticks one red note next to it.

No text, letters, numbers, runes that look like writing, logos or watermarks anywhere; tablets and scrolls carry only simple marks or small pictures. No computers, screens, cables or modern clothes. No gore, no nudity. All characters are original designs and must not resemble characters from any film, comic or game.
```

## 04-architecture-map-athena

**Карта, которой можно верить.** Глава: 2.1–2.3: архитектура как код, решения, границы.

*Мысль.* Архитектура — карта с разным масштабом; она живёт рядом с работой и меняется вместе с ней.

*Сцена.* На большом столе разложены три карты, каждая следующая крупнее: страна с дорогами, город с мастерскими, одна
мастерская с комнатами. Афина измеряет циркулем вторую. Через окно видно, как рабочие ставят у мастерской новую пристройку, и
та же пристройка свежей оранжевой краской появляется на карте. Новичок сравнивает карту с видом из окна.

*Что есть что:*

* три карты — уровни C4: система, контейнеры, части;
* пристройка на карте и за окном — схема меняется вместе с кодом;
* заборы на карте — границы контекстов.

*Проверить:* все три карты без надписей; новая пристройка узнаётся и за окном, и на карте.

*Подпись в книге:* Страна, город, дом. Карта полезна, пока меняется вместе с тем, что на ней нарисовано.

```text
Hand-painted book illustration, dark ink outlines with gouache and light watercolour washes. Limited palette: deep slate blue (#2b3a4a), ember orange (#e8742a), golden yellow (#f6b23c), warm parchment white; signal red or green only where the scene asks for it. Light parchment background that fades to plain paper at the edges, no frame. One clear action in the centre, strong simple silhouettes, few background details, readable at 10 cm width and in greyscale. Warm, calm, slightly humorous mood. A timeless workshop world inspired by ancient Greece, with bronze and gold automata. Landscape format 3:2.

Characters: ATHENA THE ARCHITECT: tall woman of about forty, dark hair pinned up, plain white and slate-blue dress, a pair of bronze compasses in her belt, a small owl on her shoulder. THE NEWCOMER: calm clean-shaven man of about forty-five with round spectacles, slate-blue tunic, a worn leather satchel with rolled drawings; curious, never foolish.

Scene: A big table with three maps side by side, each a closer view than the last: a country with roads, a town of workshops separated by low fences, one workshop with its rooms. Athena measures the middle map with her compasses. Through the window workers build a small annex to a workshop, and the same annex is being painted in fresh orange on the map. The Newcomer looks from the map to the window and back.

No text, letters, numbers, runes that look like writing, logos or watermarks anywhere; tablets and scrolls carry only simple marks or small pictures. No computers, screens, cables or modern clothes. No gore, no nudity. All characters are original designs and must not resemble characters from any film, comic or game.
```

## 05-monolith-or-street-of-workshops

**Один большой цех или улица мастерских.** Глава: 2.4 «Стили».

*Мысль.* Монолит прост, пока людей мало. Микросервисы дают свободу, но ходить друг к другу приходится по улице.

*Сцена.* Рисунок поделён на две половины без рамки между ними. Слева один огромный цех: все работают в одном зале, тесно, у
единственных ворот очередь повозок. Справа улица из пяти маленьких мастерских, у каждой своя дверь, дымок и вывеска-картинка.
Между ними по дороге бежит Гермес с письмами, а дорога длинная и местами в лужах. Гефест стоит посередине и думает: ни одна
сторона не нарисована плохой.

*Что есть что:*

* большой цех — монолит;
* отдельные мастерские — микросервисы;
* дорога с лужами — сеть: медленнее и иногда подводит;
* очередь у ворот — общий выпуск.

*Проверить:* обе стороны привлекательны; дорога между мастерскими заметна.

*Подпись в книге:* Внутри одного цеха всё рядом. На улице мастерских каждый сам себе хозяин, но до соседа ещё надо дойти.

```text
Hand-painted book illustration, dark ink outlines with gouache and light watercolour washes. Limited palette: deep slate blue (#2b3a4a), ember orange (#e8742a), golden yellow (#f6b23c), warm parchment white; signal red or green only where the scene asks for it. Light parchment background that fades to plain paper at the edges, no frame. One clear action in the centre, strong simple silhouettes, few background details, readable at 10 cm width and in greyscale. Warm, calm, slightly humorous mood. A timeless workshop world inspired by ancient Greece, with bronze and gold automata. Landscape format 3:2.

Characters: HEPHAESTUS, the master smith: broad-shouldered man of about sixty, short dark beard streaked with grey, soot on his cheeks, kind tired eyes, rolled linen sleeves, long brown leather apron, a bronze brace on his right leg; he leans on a long-handled hammer when he stands. HERMES THE MESSENGER: slim young man, short curly hair, golden-yellow scarf, small wings on his sandals, a letter bag across his chest.

Scene: One wide scene with two halves. Left: a single huge workshop hall seen in cutaway, many workers in one room, crowded, a queue of carts at its only gate. Right: a street of five small workshops, each with its own door, chimney smoke and a picture sign. Hermes runs with letters along the road between them; the road is long and has puddles. In the middle stands Hephaestus with his hand on his chin, weighing both. Neither side looks bad.

No text, letters, numbers, runes that look like writing, logos or watermarks anywhere; tablets and scrolls carry only simple marks or small pictures. No computers, screens, cables or modern clothes. No gore, no nudity. All characters are original designs and must not resemble characters from any film, comic or game.
```

## 06-contract-matching-halves

**Две половины одной пластины.** Глава: 2.5 «API и контракты».

*Мысль.* Контракт: обе стороны держат одну договорённость и могут проверить её, не встречаясь.

*Сцена.* Два ремесленника стоят по разные стороны низкой стены. У каждого половина разрезанной бронзовой пластины с неровным
краем. Половины сошлись зубец в зубец над стеной, и Афина проверяет стык. На земле лежит третья половина с подпиленным краем:
она уже не подходит, и Новичок держит её с озадаченным видом.

*Что есть что:*

* разрезанная пластина — контракт OpenAPI, Protobuf или Avro;
* стена — граница сервисов и команд;
* подпиленный край — несовместимое изменение;
* Афина — проверка совместимости в CI.

*Проверить:* линия разреза неровная и хорошо видна; испорченная половина явно не подходит.

*Подпись в книге:* Половины сходятся — можно работать порознь. Подпилил свой край — сломал чужую работу.

```text
Hand-painted book illustration, dark ink outlines with gouache and light watercolour washes. Limited palette: deep slate blue (#2b3a4a), ember orange (#e8742a), golden yellow (#f6b23c), warm parchment white; signal red or green only where the scene asks for it. Light parchment background that fades to plain paper at the edges, no frame. One clear action in the centre, strong simple silhouettes, few background details, readable at 10 cm width and in greyscale. Warm, calm, slightly humorous mood. A timeless workshop world inspired by ancient Greece, with bronze and gold automata. Landscape format 3:2.

Characters: ATHENA THE ARCHITECT: tall woman of about forty, dark hair pinned up, plain white and slate-blue dress, a pair of bronze compasses in her belt, a small owl on her shoulder. THE NEWCOMER: calm clean-shaven man of about forty-five with round spectacles, slate-blue tunic, a worn leather satchel with rolled drawings; curious, never foolish.

Scene: Two craftsmen stand on opposite sides of a low stone wall. Each holds one half of a bronze plate that was cut along an irregular toothed line; above the wall the halves fit together tooth to tooth, and Athena checks the joint closely. On the ground beside the Newcomer lies another half whose edge has been filed smooth: he holds it up, puzzled, it no longer fits anything.

No text, letters, numbers, runes that look like writing, logos or watermarks anywhere; tablets and scrolls carry only simple marks or small pictures. No computers, screens, cables or modern clothes. No gore, no nudity. All characters are original designs and must not resemble characters from any film, comic or game.
```

## 07-database-scribe-ledger

**Мнемосина записывает в книгу.** Глава: 2.6 «Данные».

*Мысль.* База данных помнит то, что нельзя потерять. Запись и сообщение о ней должны появиться вместе.

*Сцена.* Мнемосина сидит за каменным столом и вписывает новую строку в огромную книгу в бронзовом переплёте. Гефест рядом
показывает ей готовый щит. На столе у самой книги стоит лоток с письмом: письмо написано тем же пером и в ту же минуту.
Гермес уже протягивает к лотку руку, но ждёт, пока она поставит точку. За спиной Мнемосины ровные ряды таких же книг.

*Что есть что:*

* книга — база данных;
* строка в книге — запись, транзакция;
* лоток с письмом у книги — outbox;
* Гермес ждёт точки — событие уходит после коммита.

*Проверить:* лоток с письмом стоит вплотную к книге; Гермес ждёт, а не хватает.

*Подпись в книге:* Сначала строка в книге, потом письмо. Но кладут их на стол вместе.

```text
Hand-painted book illustration, dark ink outlines with gouache and light watercolour washes. Limited palette: deep slate blue (#2b3a4a), ember orange (#e8742a), golden yellow (#f6b23c), warm parchment white; signal red or green only where the scene asks for it. Light parchment background that fades to plain paper at the edges, no frame. One clear action in the centre, strong simple silhouettes, few background details, readable at 10 cm width and in greyscale. Warm, calm, slightly humorous mood. A timeless workshop world inspired by ancient Greece, with bronze and gold automata. Landscape format 3:2.

Characters: MNEMOSYNE THE SCRIBE: woman of about seventy, silver hair in one long braid, deep blue robe, ink-stained fingers, very straight back. HEPHAESTUS, the master smith: broad-shouldered man of about sixty, short dark beard streaked with grey, soot on his cheeks, kind tired eyes, rolled linen sleeves, long brown leather apron, a bronze brace on his right leg; he leans on a long-handled hammer when he stands. HERMES THE MESSENGER: slim young man, short curly hair, golden-yellow scarf, small wings on his sandals, a letter bag across his chest.

Scene: Mnemosyne sits at a stone desk and writes a new line of simple marks into a huge ledger bound in bronze. Hephaestus shows her a finished shield. Right beside the ledger stands a small tray with one sealed letter, written with the same pen at the same time. Hermes already reaches for the tray but waits politely until her pen stops. Behind her stand even rows of identical ledgers.

No text, letters, numbers, runes that look like writing, logos or watermarks anywhere; tablets and scrolls carry only simple marks or small pictures. No computers, screens, cables or modern clothes. No gore, no nudity. All characters are original designs and must not resemble characters from any film, comic or game.
```

## 08-threat-model-six-thieves

**Шесть незваных гостей.** Глава: 2.7 «Безопасность на этапе дизайна».

*Мысль.* О взломе думают по чертежу, пока дом не построен. STRIDE — шесть видов бед.

*Сцена.* На столе макет мастерской без крыши. Афина ставит на него шесть маленьких тёмных фигурок. Один надел чужую маску.
Второй подпиливает гирю весов. Третий прячет за спину руки и делает невинное лицо. Четвёртый подглядывает в замочную
скважину. Пятый загородил ворота толпой ослов. Шестой примеряет корону хозяина. Гефест держит в руке крошечный замок и
выбирает, куда его поставить.

*Что есть что:*

* чужая маска — подмена личности;
* подпиленная гиря — подмена данных;
* руки за спиной — отказ от действия;
* замочная скважина — раскрытие;
* ослы в воротах — отказ в обслуживании;
* корона — повышение прав.

*Проверить:* фигурок ровно шесть и каждую можно узнать; это макет, а не настоящее ограбление.

*Подпись в книге:* Шесть гостей, о которых лучше подумать, пока мастерская ещё из дерева и стоит на столе.

```text
Hand-painted book illustration, dark ink outlines with gouache and light watercolour washes. Limited palette: deep slate blue (#2b3a4a), ember orange (#e8742a), golden yellow (#f6b23c), warm parchment white; signal red or green only where the scene asks for it. Light parchment background that fades to plain paper at the edges, no frame. One clear action in the centre, strong simple silhouettes, few background details, readable at 10 cm width and in greyscale. Warm, calm, slightly humorous mood. A timeless workshop world inspired by ancient Greece, with bronze and gold automata. Landscape format 3:2.

Characters: ATHENA THE ARCHITECT: tall woman of about forty, dark hair pinned up, plain white and slate-blue dress, a pair of bronze compasses in her belt, a small owl on her shoulder. HEPHAESTUS, the master smith: broad-shouldered man of about sixty, short dark beard streaked with grey, soot on his cheeks, kind tired eyes, rolled linen sleeves, long brown leather apron, a bronze brace on his right leg; he leans on a long-handled hammer when he stands.

Scene: On a table stands a wooden model of the workshop without its roof. Athena places six small dark figurines on it: one wears a mask of somebody else's face; one files a weight of the scales; one hides his hands behind his back with an innocent look; one peeps through a keyhole; one blocks the gate with a herd of donkeys; one tries on the master's crown. Hephaestus holds a tiny padlock and considers where to put it.

No text, letters, numbers, runes that look like writing, logos or watermarks anywhere; tablets and scrolls carry only simple marks or small pictures. No computers, screens, cables or modern clothes. No gore, no nudity. All characters are original designs and must not resemble characters from any film, comic or game.
```

## 09-sbom-parts-with-origin

**Из чего это сделано.** Глава: 3.2–3.3: зависимости, лицензии, SBOM.

*Мысль.* Готовая вещь состоит из чужих частей. Надо знать, откуда каждая.

*Сцена.* Большой щит разобран и разложен на полотне: обод, ремни, заклёпки, пластины. Все части лежат ровно, как на чертеже,
от каждой тянется нитка к маленькой бирке с картинкой: рудник, корабль, лес, соседняя кузница. Одна заклёпка треснула и чуть
светится красным. Новичок нашёл её через лупу и тянет за её нитку, чтобы увидеть, где ещё стоят такие же.

*Что есть что:*

* разложенные части — библиотеки, зависимости;
* бирки с картинками — происхождение, SBOM;
* треснувшая заклёпка — уязвимая библиотека;
* нитка — где она используется.

*Проверить:* части разложены аккуратно, видом сверху или чуть сбоку; красная заклёпка одна.

*Подпись в книге:* Одна строка в сборке приводит с собой десятки чужих частей. Бирка скажет, чья сломалась.

```text
Hand-painted book illustration, dark ink outlines with gouache and light watercolour washes. Limited palette: deep slate blue (#2b3a4a), ember orange (#e8742a), golden yellow (#f6b23c), warm parchment white; signal red or green only where the scene asks for it. Light parchment background that fades to plain paper at the edges, no frame. One clear action in the centre, strong simple silhouettes, few background details, readable at 10 cm width and in greyscale. Warm, calm, slightly humorous mood. A timeless workshop world inspired by ancient Greece, with bronze and gold automata. Landscape format 3:2.

Characters: HEPHAESTUS, the master smith: broad-shouldered man of about sixty, short dark beard streaked with grey, soot on his cheeks, kind tired eyes, rolled linen sleeves, long brown leather apron, a bronze brace on his right leg; he leans on a long-handled hammer when he stands. THE NEWCOMER: calm clean-shaven man of about forty-five with round spectacles, slate-blue tunic, a worn leather satchel with rolled drawings; curious, never foolish.

Scene: A large shield has been taken apart and laid out neatly on a cloth: rim, straps, rivets, plates, like an exploded drawing. From every part a thin thread runs to a small tag with a picture: a mine, a ship, a forest, another forge. One rivet is cracked and glows faintly red. The Newcomer has found it with a magnifying glass and follows its thread to see where else such rivets sit. Hephaestus watches with approval.

No text, letters, numbers, runes that look like writing, logos or watermarks anywhere; tablets and scrolls carry only simple marks or small pictures. No computers, screens, cables or modern clothes. No gore, no nudity. All characters are original designs and must not resemble characters from any film, comic or game.
```

## 10-spring-tools-brought-to-bench

**Инструменты приносят сами.** Глава: 4.2 «Сервис на Spring Boot».

*Мысль.* Внедрение зависимостей: мастер говорит, что ему нужно, а приносит кто-то другой.

*Сцена.* Мастер стоит у пустого верстака и даже не оглядывается: он протянул руку и занят заготовкой. К нему с трёх сторон
подъезжают золотые треножники: один везёт молот, второй клещи, третий ведро воды. На стене над верстаком нарисованы три
предмета: молот, клещи, ведро. Мастер ничего не ищет, и у него остаётся только его работа.

*Что есть что:*

* три предмета на стене — параметры конструктора;
* треножники с инструментами — контейнер Spring;
* чистый верстак — класс, занятый одним делом.

*Проверить:* предметы на стене и в руках треножников совпадают; мастер не смотрит на инструменты.

*Подпись в книге:* Класс говорит в конструкторе, что ему нужно. Искать и приносить — не его забота.

```text
Hand-painted book illustration, dark ink outlines with gouache and light watercolour washes. Limited palette: deep slate blue (#2b3a4a), ember orange (#e8742a), golden yellow (#f6b23c), warm parchment white; signal red or green only where the scene asks for it. Light parchment background that fades to plain paper at the edges, no frame. One clear action in the centre, strong simple silhouettes, few background details, readable at 10 cm width and in greyscale. Warm, calm, slightly humorous mood. A timeless workshop world inspired by ancient Greece, with bronze and gold automata. Landscape format 3:2.

Characters: HEPHAESTUS, the master smith: broad-shouldered man of about sixty, short dark beard streaked with grey, soot on his cheeks, kind tired eyes, rolled linen sleeves, long brown leather apron, a bronze brace on his right leg; he leans on a long-handled hammer when he stands. GOLDEN TRIPODS: knee-high three-legged golden automata on tiny wheels, each with a small round furnace for a belly; they are identical and move by themselves.

Scene: Hephaestus works at a tidy bench, eyes on the iron, one open hand held out without looking. Three golden tripods roll up to him from different sides: one carries a hammer, one a pair of tongs, one a bucket of water. On the wall above the bench three small pictures show exactly these: hammer, tongs, bucket. He searches for nothing.

No text, letters, numbers, runes that look like writing, logos or watermarks anywhere; tablets and scrolls carry only simple marks or small pictures. No computers, screens, cables or modern clothes. No gore, no nudity. All characters are original designs and must not resemble characters from any film, comic or game.
```

## 11-call-or-letter

**Окликнуть или написать.** Глава: 4.3 «Взаимодействие сервисов».

*Мысль.* Синхронный вызов ждёт ответа. Сообщение подождёт получателя само.

*Сцена.* Две сцены рядом. Слева кузнец кричит через улицу в окно склада и стоит с поднятой рукой: пока не ответят, он не
работает, а его железо остывает. Справа другой кузнец отдал письмо Гермесу и уже снова куёт. У закрытой двери соседа, на
которой висит замок, стоит ящик, и письмо спокойно лежит в нём.

*Что есть что:*

* крик в окно — синхронный вызов HTTP;
* остывающее железо — занятый поток;
* письмо в ящике — событие в брокере;
* закрытая дверь — получатель выключен, но ничего не потеряно.

*Проверить:* слева кузнец бездействует, справа работает; письмо лежит в ящике у закрытой двери.

*Подпись в книге:* Крикнуть быстрее, если сосед дома. Письмо дождётся его и в отпуске.

```text
Hand-painted book illustration, dark ink outlines with gouache and light watercolour washes. Limited palette: deep slate blue (#2b3a4a), ember orange (#e8742a), golden yellow (#f6b23c), warm parchment white; signal red or green only where the scene asks for it. Light parchment background that fades to plain paper at the edges, no frame. One clear action in the centre, strong simple silhouettes, few background details, readable at 10 cm width and in greyscale. Warm, calm, slightly humorous mood. A timeless workshop world inspired by ancient Greece, with bronze and gold automata. Landscape format 3:2.

Characters: HERMES THE MESSENGER: slim young man, short curly hair, golden-yellow scarf, small wings on his sandals, a letter bag across his chest. THE NEWCOMER: calm clean-shaven man of about forty-five with round spectacles, slate-blue tunic, a worn leather satchel with rolled drawings; curious, never foolish.

Scene: Two scenes side by side. Left: a smith shouts across the street to the window of a storehouse and stands waiting with a raised hand; behind him his iron cools from orange to grey. Right: another smith has given a letter to Hermes and is already hammering again; Hermes drops the letter into a box beside a neighbour's closed, padlocked door, where it lies safely. The Newcomer stands between the scenes and compares.

No text, letters, numbers, runes that look like writing, logos or watermarks anywhere; tablets and scrolls carry only simple marks or small pictures. No computers, screens, cables or modern clothes. No gore, no nudity. All characters are original designs and must not resemble characters from any film, comic or game.
```

## 12-kafka-ship-journal

**Судовой журнал, который читают все.** Глава: 4.3.6–4.3.12: Kafka.

*Мысль.* Kafka — журнал: пишут только в конец, а каждый читает со своей закладки.

*Сцена.* На палубе корабля на длинном столе развёрнут журнал-свиток, он уходит за край стола. Писарь дописывает в самый
конец. Вдоль свитка стоят три читателя, у каждого своя цветная закладка. Один читает рядом с пером. Второй отстал на
несколько шагов. Третий только пришёл и начинает с самого начала. Никто не вырывает листов и не мешает другим.

*Что есть что:*

* свиток — партиция, журнал;
* перо в конце — запись только в конец;
* закладки — офсеты групп;
* отставший читатель — лаг.

*Проверить:* видно начало и конец свитка; три закладки на разных местах.

*Подпись в книге:* Писатель один, читателей сколько угодно, и у каждого своя закладка.

```text
Hand-painted book illustration, dark ink outlines with gouache and light watercolour washes. Limited palette: deep slate blue (#2b3a4a), ember orange (#e8742a), golden yellow (#f6b23c), warm parchment white; signal red or green only where the scene asks for it. Light parchment background that fades to plain paper at the edges, no frame. One clear action in the centre, strong simple silhouettes, few background details, readable at 10 cm width and in greyscale. Warm, calm, slightly humorous mood. A timeless workshop world inspired by ancient Greece, with bronze and gold automata. Landscape format 3:2.

Characters: HERMES THE MESSENGER: slim young man, short curly hair, golden-yellow scarf, small wings on his sandals, a letter bag across his chest.

Scene: On the deck of a sailing ship a very long ledger scroll is unrolled along a table and hangs over its end. A ship's clerk adds a line at the very end. Three readers stand along the scroll, each with a ribbon bookmark of a different shade: the first reads right beside the pen, the second is several steps behind, the third has just arrived and starts at the very beginning. Nobody tears anything out, nobody disturbs the others. Hermes leans on the rail.

No text, letters, numbers, runes that look like writing, logos or watermarks anywhere; tablets and scrolls carry only simple marks or small pictures. No computers, screens, cables or modern clothes. No gore, no nudity. All characters are original designs and must not resemble characters from any film, comic or game.
```

## 13-circuit-breaker-sluice-gate

**Закрыть одну заслонку.** Глава: 4.4 «Надёжность».

*Мысль.* Предохранитель отделяет больного соседа, чтобы не остановилась вся мастерская.

*Сцена.* Мастерскую питают водяные желоба: от главного канала расходятся четыре рукава, на каждом колесо. Одно колесо сломано
и заклинило, вода перед ним поднимается и вот-вот зальёт весь пол. Гефест опускает бронзовую заслонку только в этом рукаве.
Остальные три колеса крутятся как прежде. Рядом стоит полное ведро: запасная вода на первое время.

*Что есть что:*

* сломанное колесо — сосед, который не отвечает;
* подступающая вода — ожидающие потоки;
* заслонка — предохранитель, circuit breaker;
* ведро — запасной ответ, fallback.

*Проверить:* закрыт один рукав из четырёх; остальные колёса явно крутятся.

*Подпись в книге:* Одна закрытая заслонка — и работают три колеса из четырёх, а не ноль.

```text
Hand-painted book illustration, dark ink outlines with gouache and light watercolour washes. Limited palette: deep slate blue (#2b3a4a), ember orange (#e8742a), golden yellow (#f6b23c), warm parchment white; signal red or green only where the scene asks for it. Light parchment background that fades to plain paper at the edges, no frame. One clear action in the centre, strong simple silhouettes, few background details, readable at 10 cm width and in greyscale. Warm, calm, slightly humorous mood. A timeless workshop world inspired by ancient Greece, with bronze and gold automata. Landscape format 3:2.

Characters: HEPHAESTUS, the master smith: broad-shouldered man of about sixty, short dark beard streaked with grey, soot on his cheeks, kind tired eyes, rolled linen sleeves, long brown leather apron, a bronze brace on his right leg; he leans on a long-handled hammer when he stands.

Scene: Water channels drive the workshop: a main channel splits into four, each with a wooden water wheel. One wheel is broken and jammed, the water in front of it rises and is about to flood the floor. Hephaestus lowers a bronze sluice gate in this one channel only. The other three wheels keep turning. A full bucket stands ready beside the closed gate.

No text, letters, numbers, runes that look like writing, logos or watermarks anywhere; tablets and scrolls carry only simple marks or small pictures. No computers, screens, cables or modern clothes. No gore, no nudity. All characters are original designs and must not resemble characters from any film, comic or game.
```

## 14-saga-steps-back

**Два шага вперёд и два назад.** Глава: 4.4.8 «Сага».

*Мысль.* Общей транзакции нет: если шаг не удался, сделанное отменяют по одному, в обратном порядке.

*Сцена.* Четыре мастера стоят в ряд и передают заказ. Первый записал его, второй принял монеты, третий развёл руками: полка
за ним пуста. Четвёртый, с повозкой, ещё не начинал и просто ждёт. От третьего ведут следы обратно: второй уже возвращает
монеты покупательнице, первый вычёркивает строку. Все спокойны.

*Что есть что:*

* ряд мастеров — участники саги;
* пустая полка — отказ на третьем шаге;
* возврат монет — компенсация;
* следы в обратную сторону — обратный порядок.

*Проверить:* пустая полка за третьим; монеты возвращаются покупательнице; четвёртый не участвует.

*Подпись в книге:* Изделия нет — деньги возвращают. Не волшебством, а отдельным шагом назад.

```text
Hand-painted book illustration, dark ink outlines with gouache and light watercolour washes. Limited palette: deep slate blue (#2b3a4a), ember orange (#e8742a), golden yellow (#f6b23c), warm parchment white; signal red or green only where the scene asks for it. Light parchment background that fades to plain paper at the edges, no frame. One clear action in the centre, strong simple silhouettes, few background details, readable at 10 cm width and in greyscale. Warm, calm, slightly humorous mood. A timeless workshop world inspired by ancient Greece, with bronze and gold automata. Landscape format 3:2.

Scene: Four craftsmen stand in a row and pass an order along. The first has noted it, the second has taken coins, the third spreads his hands: the shelf behind him is empty. The fourth, with a cart, has not started and simply waits. Glowing footprints lead back from the third: the second already returns the coins to a woman customer, the first crosses out his line. Everyone is calm.

No text, letters, numbers, runes that look like writing, logos or watermarks anywhere; tablets and scrolls carry only simple marks or small pictures. No computers, screens, cables or modern clothes. No gore, no nudity. All characters are original designs and must not resemble characters from any film, comic or game.
```

## 15-oauth-inn-key

**Ключ от одной комнаты.** Глава: 4.6 «Безопасность приложения».

*Мысль.* Паспорт показывают один раз, а ходят с карточкой: она открывает своё и перестаёт работать.

*Сцена.* Постоялый двор. За стойкой хозяйка только что посмотрела грамоту Новичка и вернула её ему в сумку. Взамен она даёт
маленький бронзовый жетон на шнурке, на нём песочные часы. По коридору три двери: перед одной жетон светится, две другие
остаются тёмными. Цербер лежит в коридоре и нюхает жетон, а не человека.

*Что есть что:*

* грамота — пароль: его видит только сервер входа;
* хозяйка за стойкой — Keycloak;
* жетон — токен доступа;
* песочные часы — срок действия;
* одна светящаяся дверь — права.

*Проверить:* светится одна дверь из трёх; грамота возвращается владельцу.

*Подпись в книге:* Грамоту видели один раз, у стойки. Дальше двери знают только жетон.

```text
Hand-painted book illustration, dark ink outlines with gouache and light watercolour washes. Limited palette: deep slate blue (#2b3a4a), ember orange (#e8742a), golden yellow (#f6b23c), warm parchment white; signal red or green only where the scene asks for it. Light parchment background that fades to plain paper at the edges, no frame. One clear action in the centre, strong simple silhouettes, few background details, readable at 10 cm width and in greyscale. Warm, calm, slightly humorous mood. A timeless workshop world inspired by ancient Greece, with bronze and gold automata. Landscape format 3:2.

Characters: THE NEWCOMER: calm clean-shaven man of about forty-five with round spectacles, slate-blue tunic, a worn leather satchel with rolled drawings; curious, never foolish. CERBERUS: a big three-headed black guard dog with a bronze collar, serious but good-natured.

Scene: A roadside inn. Behind the counter the landlady has just checked the Newcomer's sealed document, which goes back into his satchel; in exchange she hands him a small bronze token on a cord, with a tiny hourglass set in it. Down the corridor are three doors: the lock of one glows in the same colour as the token, the other two stay dark. Cerberus lies in the corridor and sniffs the token, not the man.

No text, letters, numbers, runes that look like writing, logos or watermarks anywhere; tablets and scrolls carry only simple marks or small pictures. No computers, screens, cables or modern clothes. No gore, no nudity. All characters are original designs and must not resemble characters from any film, comic or game.
```

## 16-testing-red-and-green-fire

**Красный огонь и зелёный.** Глава: 4.8–4.9: тесты и качество.

*Мысль.* Вещь проверяет не мастер на глаз, а испытание, которое умеет сказать «нет».

*Сцена.* Испытательный двор. В ряд стоят три стойки с мечами. Перед каждой треножник бьёт по клинку маленьким молоточком. Над
двумя стойками горит зелёное пламя, над третьей красное: клинок треснул. Афина не сердится, она указывает на трещину, а
Гефест уже несёт этот меч обратно к огню. У ворот ждут повозки: их не выпустят, пока все огни не станут зелёными.

*Что есть что:*

* треножники с молоточками — автоматические тесты;
* красное пламя — упавший тест;
* повозки у ворот — выпуск ждёт зелёного.

*Проверить:* два зелёных огня и один красный; красный отличается и в чёрно-белом: у него клинок с трещиной.

*Подпись в книге:* Испытание, которое ни разу не сказало «нет», ничего не доказывает.

```text
Hand-painted book illustration, dark ink outlines with gouache and light watercolour washes. Limited palette: deep slate blue (#2b3a4a), ember orange (#e8742a), golden yellow (#f6b23c), warm parchment white; signal red or green only where the scene asks for it. Light parchment background that fades to plain paper at the edges, no frame. One clear action in the centre, strong simple silhouettes, few background details, readable at 10 cm width and in greyscale. Warm, calm, slightly humorous mood. A timeless workshop world inspired by ancient Greece, with bronze and gold automata. Landscape format 3:2.

Characters: ATHENA THE ARCHITECT: tall woman of about forty, dark hair pinned up, plain white and slate-blue dress, a pair of bronze compasses in her belt, a small owl on her shoulder. HEPHAESTUS, the master smith: broad-shouldered man of about sixty, short dark beard streaked with grey, soot on his cheeks, kind tired eyes, rolled linen sleeves, long brown leather apron, a bronze brace on his right leg; he leans on a long-handled hammer when he stands. GOLDEN TRIPODS: knee-high three-legged golden automata on tiny wheels, each with a small round furnace for a belly; they are identical and move by themselves.

Scene: A testing yard. Three stands with swords in a row; in front of each a golden tripod taps the blade with a tiny hammer. Above two stands burns a green flame, above the third a red one: that blade has cracked. Athena points at the crack without anger, Hephaestus already carries this sword back to the fire. At the closed gate behind them loaded carts wait.

No text, letters, numbers, runes that look like writing, logos or watermarks anywhere; tablets and scrolls carry only simple marks or small pictures. No computers, screens, cables or modern clothes. No gore, no nudity. All characters are original designs and must not resemble characters from any film, comic or game.
```

## 17-ai-golden-maiden

**Помощница советует, решает человек.** Глава: 4.11 «ИИ в сервисе».

*Мысль.* Модель красиво предлагает. Проверяет справочник, а корзину меняет человек.

*Сцена.* Золотая помощница стоит у полки с изделиями и показывает покупательнице на топор. Вторая её рука лежит на раскрытом
справочнике: она отвечает по книге. За спиной у неё, в облачке пара, виден топор с тремя лезвиями, которого не бывает, и
Новичок вежливо прикрывает его ладонью. Корзина стоит у ног покупательницы, и кладёт в неё только она сама.

*Что есть что:*

* помощница — языковая модель;
* раскрытый справочник — RAG: ответ по найденному;
* невозможный топор в облачке — выдумка модели;
* Новичок — проверка ответа кодом;
* корзина у ног покупательницы — действие подтверждает человек.

*Проверить:* невозможный топор в облачке, а не на полке; к корзине прикасается только покупательница.

*Подпись в книге:* Она отвечает быстро и красиво. Поэтому рядом лежит справочник, а корзина стоит не у неё.

```text
Hand-painted book illustration, dark ink outlines with gouache and light watercolour washes. Limited palette: deep slate blue (#2b3a4a), ember orange (#e8742a), golden yellow (#f6b23c), warm parchment white; signal red or green only where the scene asks for it. Light parchment background that fades to plain paper at the edges, no frame. One clear action in the centre, strong simple silhouettes, few background details, readable at 10 cm width and in greyscale. Warm, calm, slightly humorous mood. A timeless workshop world inspired by ancient Greece, with bronze and gold automata. Landscape format 3:2.

Characters: THE GOLDEN MAIDEN: a graceful golden automaton shaped like a young woman in a simple long dress, visible fine seams at the joints, polite attentive face. THE NEWCOMER: calm clean-shaven man of about forty-five with round spectacles, slate-blue tunic, a worn leather satchel with rolled drawings; curious, never foolish. HEPHAESTUS, the master smith: broad-shouldered man of about sixty, short dark beard streaked with grey, soot on his cheeks, kind tired eyes, rolled linen sleeves, long brown leather apron, a bronze brace on his right leg; he leans on a long-handled hammer when he stands.

Scene: The Golden Maiden stands at a shelf of goods and politely points a woman customer to an axe; her other hand rests on an open handbook with pictures. Behind her, in a small puff of steam, floats an impossible axe with three blades; the Newcomer courteously covers it with his hand. The basket stands at the customer's feet and only the customer puts things into it. Hephaestus watches from the back.

No text, letters, numbers, runes that look like writing, logos or watermarks anywhere; tablets and scrolls carry only simple marks or small pictures. No computers, screens, cables or modern clothes. No gore, no nudity. All characters are original designs and must not resemble characters from any film, comic or game.
```

## 18-ci-small-pieces-every-hour

**Собирать каждый час.** Глава: 5.1 «CI на GitHub Actions».

*Мысль.* Маленькие куски соединяются легко, если соединять их часто.

*Сцена.* Посреди двора собирают большой бронзовый мост. К нему по одной подъезжают тележки с маленькими деталями от разных
мастеров. Водяной молот сам пробует, встала ли деталь на место: одна подошла, следующая уже на подходе. В дальнем углу для
сравнения стоит гора огромных кусков, которые делали порознь, и двое мастеров не могут их состыковать.

*Что есть что:*

* маленькие детали — частые коммиты;
* водяной молот — сборочный сервер, CI;
* гора огромных кусков — «ад слияний».

*Проверить:* главное — ровный ход маленьких деталей; неудача в углу мельче и дальше.

*Подпись в книге:* Соединять больно? Значит, делайте это чаще и маленькими кусками.

```text
Hand-painted book illustration, dark ink outlines with gouache and light watercolour washes. Limited palette: deep slate blue (#2b3a4a), ember orange (#e8742a), golden yellow (#f6b23c), warm parchment white; signal red or green only where the scene asks for it. Light parchment background that fades to plain paper at the edges, no frame. One clear action in the centre, strong simple silhouettes, few background details, readable at 10 cm width and in greyscale. Warm, calm, slightly humorous mood. A timeless workshop world inspired by ancient Greece, with bronze and gold automata. Landscape format 3:2.

Characters: GOLDEN TRIPODS: knee-high three-legged golden automata on tiny wheels, each with a small round furnace for a belly; they are identical and move by themselves.

Scene: In the middle of a yard a large bronze bridge is being assembled. Small carts pushed by golden tripods arrive one by one, each with one small part from a different craftsman. A water-driven hammer tests by itself whether each part sits right: one has just clicked into place, the next is coming. In a far corner, for contrast, two smiths struggle to join two enormous mismatched pieces that were made apart.

No text, letters, numbers, runes that look like writing, logos or watermarks anywhere; tablets and scrolls carry only simple marks or small pictures. No computers, screens, cables or modern clothes. No gore, no nudity. All characters are original designs and must not resemble characters from any film, comic or game.
```

## 19-container-same-chest-everywhere

**Один и тот же сундук.** Глава: 5.2 «Образы», 3.1 Docker.

*Мысль.* Контейнер: вещь едет вместе со всем, что ей нужно, и везде открывается одинаково.

*Сцена.* Один и тот же бронзовый сундук показан трижды, в трёх местах: на верстаке, на палубе корабля в шторм и в чужом южном
городе. Он открыт, и внутри каждый раз одно и то же: маленький горн, инструменты, мешочек угля, фляга воды. Горн горит
одинаково ровно. Вокруг всё разное: погода, люди, земля.

*Что есть что:*

* сундук — образ контейнера;
* всё нужное внутри — зависимости и среда;
* три места — ноутбук, CI, рабочий сервер;
* одинаковый огонь — одинаковая работа.

*Проверить:* сундук и содержимое во всех трёх местах одинаковы; огонь одинаковый даже в шторм.

*Подпись в книге:* На верстаке, в море и в чужом городе внутри одно и то же.

```text
Hand-painted book illustration, dark ink outlines with gouache and light watercolour washes. Limited palette: deep slate blue (#2b3a4a), ember orange (#e8742a), golden yellow (#f6b23c), warm parchment white; signal red or green only where the scene asks for it. Light parchment background that fades to plain paper at the edges, no frame. One clear action in the centre, strong simple silhouettes, few background details, readable at 10 cm width and in greyscale. Warm, calm, slightly humorous mood. A timeless workshop world inspired by ancient Greece, with bronze and gold automata. Landscape format 3:2.

Scene: The same open bronze chest shown three times in three places, from left to right: on a workbench in the forge, on the deck of a ship in a storm, on a square in a foreign southern town. Inside it is always the same: a small furnace burning with the same steady flame, the same tools, a bag of coal, a water flask. Everything around differs: weather, people, ground.

No text, letters, numbers, runes that look like writing, logos or watermarks anywhere; tablets and scrolls carry only simple marks or small pictures. No computers, screens, cables or modern clothes. No gore, no nudity. All characters are original designs and must not resemble characters from any film, comic or game.
```

## 20-signed-seal-cerberus-gate

**Печать у ворот.** Глава: 5.3 «Цепочка поставок».

*Мысль.* Кластер пускает только то, что подписано и проверено. Имя на ящике ещё ничего не доказывает.

*Сцена.* Ворота крепости. К ним подъехали две повозки с одинаковыми сундуками. На первом целая восковая печать со знаком
пламени, рядом приложен список частей с картинками. На втором печать сломана. Три головы Цербера заняты делом: одна смотрит
на печать, вторая на список, третья обнюхивает сам сундук. Управляющий поднял решётку для первой повозки и опустил перед
второй.

*Что есть что:*

* восковая печать — подпись образа, cosign;
* список частей — SBOM и отчёт об уязвимостях;
* три головы — три проверки;
* решётка — контроллер допуска, Kyverno.

*Проверить:* сундуки одинаковы, различается печать; каждая голова занята своим.

*Подпись в книге:* Сундуки одинаковые. Печать — нет.

```text
Hand-painted book illustration, dark ink outlines with gouache and light watercolour washes. Limited palette: deep slate blue (#2b3a4a), ember orange (#e8742a), golden yellow (#f6b23c), warm parchment white; signal red or green only where the scene asks for it. Light parchment background that fades to plain paper at the edges, no frame. One clear action in the centre, strong simple silhouettes, few background details, readable at 10 cm width and in greyscale. Warm, calm, slightly humorous mood. A timeless workshop world inspired by ancient Greece, with bronze and gold automata. Landscape format 3:2.

Characters: CERBERUS: a big three-headed black guard dog with a bronze collar, serious but good-natured. THE STEWARD: a tall friendly bronze automaton with a lantern in one hand and a ring of keys at its belt, smooth oval face with two glowing amber eyes.

Scene: The gate of a fortress. Two carts with identical chests have arrived. The first chest has an intact wax seal with a flame emblem and a list of parts drawn as small pictures. The seal of the second is broken. The three heads of Cerberus each do one job: one looks at the seal, one at the list, one sniffs the chest. The Steward has raised the portcullis for the first cart and lowered it in front of the second.

No text, letters, numbers, runes that look like writing, logos or watermarks anywhere; tablets and scrolls carry only simple marks or small pictures. No computers, screens, cables or modern clothes. No gore, no nudity. All characters are original designs and must not resemble characters from any film, comic or game.
```

## 21-gitops-argo-harbour

**Гавань по чертежу.** Глава: 5.6 «GitOps: Argo CD», 5.5 «Инфраструктура как код».

*Мысль.* Правда лежит в книге. Что поменяли руками, вернётся; хочешь иначе — измени запись.

*Сцена.* Гавань, у причалов стоят корабли. На возвышении Мнемосина держит раскрытую книгу с рисунком гавани: четыре корабля,
четыре места. Ночью кто-то перетащил один корабль на чужой причал. Управляющий с фонарём уже сверил вид с книгой и канатом
тянет корабль обратно. Новичок понял правило: он не спорит с кораблём, а протягивает Мнемосине новый рисунок страницы.

*Что есть что:*

* книга с рисунком гавани — репозиторий Git;
* настоящая гавань — кластер;
* сдвинутый корабль — ручная правка, дрейф;
* управляющий с канатом — Argo CD, selfHeal;
* новый рисунок — pull request.

*Проверить:* на рисунке в книге видны четыре корабля на своих местах; новый рисунок отдают книге, а не гавани.

*Подпись в книге:* Передвинешь корабль руками — вернут. Хочешь иначе — принеси новую страницу.

```text
Hand-painted book illustration, dark ink outlines with gouache and light watercolour washes. Limited palette: deep slate blue (#2b3a4a), ember orange (#e8742a), golden yellow (#f6b23c), warm parchment white; signal red or green only where the scene asks for it. Light parchment background that fades to plain paper at the edges, no frame. One clear action in the centre, strong simple silhouettes, few background details, readable at 10 cm width and in greyscale. Warm, calm, slightly humorous mood. A timeless workshop world inspired by ancient Greece, with bronze and gold automata. Landscape format 3:2.

Characters: THE STEWARD: a tall friendly bronze automaton with a lantern in one hand and a ring of keys at its belt, smooth oval face with two glowing amber eyes. MNEMOSYNE THE SCRIBE: woman of about seventy, silver hair in one long braid, deep blue robe, ink-stained fingers, very straight back. THE NEWCOMER: calm clean-shaven man of about forty-five with round spectacles, slate-blue tunic, a worn leather satchel with rolled drawings; curious, never foolish.

Scene: A harbour at dawn with sailing ships at their piers. On a terrace Mnemosyne holds an open book with a drawing of the harbour: four ships, four places. Somebody has moved one ship to the wrong pier. The Steward with its lantern has compared the view with the book and pulls the ship back by a rope. The Newcomer has understood the rule: he does not touch the ship but offers Mnemosyne a new drawing for the page.

No text, letters, numbers, runes that look like writing, logos or watermarks anywhere; tablets and scrolls carry only simple marks or small pictures. No computers, screens, cables or modern clothes. No gore, no nudity. All characters are original designs and must not resemble characters from any film, comic or game.
```

## 22-canary-on-new-bridge

**Сначала один путник.** Глава: 5.7 «Стратегии выкатки».

*Мысль.* Новую версию сначала видит один из двадцати. Стало плохо — путь назад уже готов.

*Сцена.* Через ущелье ведут два моста. Старый каменный, по нему спокойно идёт толпа. Рядом новый бронзовый, на нём только
один путник с клеткой, в клетке поёт жёлтая канарейка. Управляющий держит руку на рычаге развилки и готов в любой миг вернуть
путника на старый мост. Афина с берега следит за птицей, а не за красотой моста.

*Что есть что:*

* каменный мост — стабильная версия;
* бронзовый мост — новая версия;
* один путник — малая доля трафика;
* канарейка — метрики;
* рычаг — откат.

*Проверить:* на новом мосту ровно один человек; канарейка бодрая и заметная.

*Подпись в книге:* Девятнадцать идут по старому мосту и ничего не замечают. Двадцатый проверяет новый.

```text
Hand-painted book illustration, dark ink outlines with gouache and light watercolour washes. Limited palette: deep slate blue (#2b3a4a), ember orange (#e8742a), golden yellow (#f6b23c), warm parchment white; signal red or green only where the scene asks for it. Light parchment background that fades to plain paper at the edges, no frame. One clear action in the centre, strong simple silhouettes, few background details, readable at 10 cm width and in greyscale. Warm, calm, slightly humorous mood. A timeless workshop world inspired by ancient Greece, with bronze and gold automata. Landscape format 3:2.

Characters: THE STEWARD: a tall friendly bronze automaton with a lantern in one hand and a ring of keys at its belt, smooth oval face with two glowing amber eyes. ATHENA THE ARCHITECT: tall woman of about forty, dark hair pinned up, plain white and slate-blue dress, a pair of bronze compasses in her belt, a small owl on her shoulder.

Scene: Two bridges cross a gorge. The old stone one carries a calm crowd. Beside it a new bronze bridge carries a single traveller holding a cage with a singing yellow canary. The Steward keeps its hand on the lever of the fork, ready to send the traveller back to the stone bridge at any moment. Athena on the bank watches the bird, not the beauty of the bridge.

No text, letters, numbers, runes that look like writing, logos or watermarks anywhere; tablets and scrolls carry only simple marks or small pictures. No computers, screens, cables or modern clothes. No gore, no nudity. All characters are original designs and must not resemble characters from any film, comic or game.
```

## 23-kubernetes-steward-and-tripods

**Управляющий большого дома.** Глава: 6.1 «Платформа: Kubernetes».

*Мысль.* Kubernetes расставляет работников по комнатам, замечает упавших и ставит новых.

*Сцена.* Большой дом в разрезе: три этажа, на каждом по две комнаты. В комнатах работают одинаковые золотые треножники, у
каждого горит свой маленький горн. В одной комнате треножник опрокинулся и погас. Управляющий уже вкатывает на его место
нового, такого же. В другой комнате провалился пол, и её треножники сами переезжают по лестнице в свободные. Гефест внизу
принимает заказы и ничего не замечает.

*Что есть что:*

* комнаты — узлы, серверы;
* треножники — поды;
* новый вместо упавшего — самовосстановление;
* переезд — перенос с упавшего узла;
* Гефест внизу — пользователь не заметил сбоя.

*Проверить:* упавший треножник один и погасший; замена выглядит точно так же.

*Подпись в книге:* Упавшего не чинят и не оплакивают. На его место ставят такого же.

```text
Hand-painted book illustration, dark ink outlines with gouache and light watercolour washes. Limited palette: deep slate blue (#2b3a4a), ember orange (#e8742a), golden yellow (#f6b23c), warm parchment white; signal red or green only where the scene asks for it. Light parchment background that fades to plain paper at the edges, no frame. One clear action in the centre, strong simple silhouettes, few background details, readable at 10 cm width and in greyscale. Warm, calm, slightly humorous mood. A timeless workshop world inspired by ancient Greece, with bronze and gold automata. Landscape format 3:2.

Characters: THE STEWARD: a tall friendly bronze automaton with a lantern in one hand and a ring of keys at its belt, smooth oval face with two glowing amber eyes. GOLDEN TRIPODS: knee-high three-legged golden automata on tiny wheels, each with a small round furnace for a belly; they are identical and move by themselves. HEPHAESTUS, the master smith: broad-shouldered man of about sixty, short dark beard streaked with grey, soot on his cheeks, kind tired eyes, rolled linen sleeves, long brown leather apron, a bronze brace on his right leg; he leans on a long-handled hammer when he stands.

Scene: A large house in cutaway: three floors, two rooms on each. In the rooms identical golden tripods work, a small flame in each belly. In one room a tripod has toppled over and gone out; the Steward already rolls in a new identical one to take its place. In another room the floor has caved in, and its tripods move by themselves over the stairs to free rooms. Downstairs Hephaestus serves a customer and notices nothing.

No text, letters, numbers, runes that look like writing, logos or watermarks anywhere; tablets and scrolls carry only simple marks or small pictures. No computers, screens, cables or modern clothes. No gore, no nudity. All characters are original designs and must not resemble characters from any film, comic or game.
```

## 24-autoscaling-more-forges-open

**Открыть ещё горны.** Глава: 6.2 «Масштабирование».

*Мысль.* Работников добавляют по длине очереди, а потом отпускают. Но склад по-прежнему один.

*Сцена.* Праздничный день. Перед мастерской длинный ряд заказов-свитков на верёвке, как бельё. Управляющий смотрит на длину
верёвки, а не на пот кузнецов, и открывает новые горны: пять уже горят, к двум свободным подъезжают треножники. Справа та же
мастерская на рассвете: верёвка пуста, горит один горн. А за горнами видно узкое место: одна-единственная дверь склада, и у
неё уже толпятся.

*Что есть что:*

* свитки на верёвке — лаг, длина очереди;
* новые горны — новые поды, KEDA;
* рассвет, один горн — масштаб вниз;
* одна дверь склада — база данных как узкое место.

*Проверить:* длина верёвки со свитками бросается в глаза; дверь склада одна.

*Подпись в книге:* Горнов стало семь. Дверь склада осталась одна.

```text
Hand-painted book illustration, dark ink outlines with gouache and light watercolour washes. Limited palette: deep slate blue (#2b3a4a), ember orange (#e8742a), golden yellow (#f6b23c), warm parchment white; signal red or green only where the scene asks for it. Light parchment background that fades to plain paper at the edges, no frame. One clear action in the centre, strong simple silhouettes, few background details, readable at 10 cm width and in greyscale. Warm, calm, slightly humorous mood. A timeless workshop world inspired by ancient Greece, with bronze and gold automata. Landscape format 3:2.

Characters: GOLDEN TRIPODS: knee-high three-legged golden automata on tiny wheels, each with a small round furnace for a belly; they are identical and move by themselves. THE STEWARD: a tall friendly bronze automaton with a lantern in one hand and a ring of keys at its belt, smooth oval face with two glowing amber eyes.

Scene: A festive busy day at the workshop. A long row of order scrolls hangs on a line like laundry. The Steward looks at the length of the line, not at the sweat of the smiths, and opens more forges: five burn already, golden tripods roll towards two free ones. On the right edge, the same place at quiet dawn: the line is empty and one forge burns. Behind the busy forges a bottleneck: the storehouse has a single door and a crowd is forming there.

No text, letters, numbers, runes that look like writing, logos or watermarks anywhere; tablets and scrolls carry only simple marks or small pictures. No computers, screens, cables or modern clothes. No gore, no nudity. All characters are original designs and must not resemble characters from any film, comic or game.
```

## 25-secrets-vault

**Сейф, который записывает всех.** Глава: 6.3 «Секреты и сертификаты».

*Мысль.* Пароль не пишут на стене. Программа показывает, кто она, и получает только своё.

*Сцена.* Комната с круглым бронзовым сейфом. Перед ним треножник показывает жетон, и ящичек с одним маленьким ключом
выдвигается именно к нему. Остальные ящички закрыты. Мнемосина сбоку отмечает в книге, кто приходил. На дальней стене видно
старое место: гвоздь и бледный след от ключа, который раньше висел у всех на виду.

*Что есть что:*

* сейф — OpenBao;
* жетон треножника — учётная запись сервиса;
* один ящичек — минимальные права;
* запись в книге — журнал аудита;
* пустой гвоздь — пароль в репозитории.

*Проверить:* выдвинут один ящичек; пустой гвоздь с бледным следом виден, но не главный.

*Подпись в книге:* Каждому выдают только его ключ и записывают, кто приходил.

```text
Hand-painted book illustration, dark ink outlines with gouache and light watercolour washes. Limited palette: deep slate blue (#2b3a4a), ember orange (#e8742a), golden yellow (#f6b23c), warm parchment white; signal red or green only where the scene asks for it. Light parchment background that fades to plain paper at the edges, no frame. One clear action in the centre, strong simple silhouettes, few background details, readable at 10 cm width and in greyscale. Warm, calm, slightly humorous mood. A timeless workshop world inspired by ancient Greece, with bronze and gold automata. Landscape format 3:2.

Characters: GOLDEN TRIPODS: knee-high three-legged golden automata on tiny wheels, each with a small round furnace for a belly; they are identical and move by themselves. MNEMOSYNE THE SCRIBE: woman of about seventy, silver hair in one long braid, deep blue robe, ink-stained fingers, very straight back.

Scene: A quiet room with a round bronze vault full of small drawers. A golden tripod shows its token, and exactly one drawer with one small key slides out towards it; all other drawers stay shut. At the side Mnemosyne notes in her book who came. On the far wall an empty nail and the pale outline of a key that used to hang there for everybody to see.

No text, letters, numbers, runes that look like writing, logos or watermarks anywhere; tablets and scrolls carry only simple marks or small pictures. No computers, screens, cables or modern clothes. No gore, no nudity. All characters are original designs and must not resemble characters from any film, comic or game.
```

## 26-backup-raised-from-copy

**Копия, которую проверили.** Глава: 6.4 «Резервное копирование».

*Мысль.* Копия чего-то стоит, только если из неё уже восстанавливались.

*Сцена.* После пожара. На каменном столе лежит обугленная книга. Новичок и Мнемосина уже принесли из дома на соседнем холме
сундук и достают из него такую же, целую. Мнемосина дописывает последние строки по пачке свежих листков, которые сыпались в
сундук каждый час. Гефест держит песочные часы: он меряет, сколько заняло восстановление. Настроение деловое, без отчаяния:
они делали это много раз.

*Что есть что:*

* сундук на другом холме — копия в другом месте;
* пачка листков — журнал WAL, восстановление на момент времени;
* песочные часы — RTO;
* последние недописанные строки — RPO.

*Проверить:* обугленная и целая книга одинаковы по виду; дом на соседнем холме виден в окне.

*Подпись в книге:* Копию держат на другом холме. А дорогу к ней проходят заранее, с часами в руках.

```text
Hand-painted book illustration, dark ink outlines with gouache and light watercolour washes. Limited palette: deep slate blue (#2b3a4a), ember orange (#e8742a), golden yellow (#f6b23c), warm parchment white; signal red or green only where the scene asks for it. Light parchment background that fades to plain paper at the edges, no frame. One clear action in the centre, strong simple silhouettes, few background details, readable at 10 cm width and in greyscale. Warm, calm, slightly humorous mood. A timeless workshop world inspired by ancient Greece, with bronze and gold automata. Landscape format 3:2.

Characters: MNEMOSYNE THE SCRIBE: woman of about seventy, silver hair in one long braid, deep blue robe, ink-stained fingers, very straight back. THE NEWCOMER: calm clean-shaven man of about forty-five with round spectacles, slate-blue tunic, a worn leather satchel with rolled drawings; curious, never foolish. HEPHAESTUS, the master smith: broad-shouldered man of about sixty, short dark beard streaked with grey, soot on his cheeks, kind tired eyes, rolled linen sleeves, long brown leather apron, a bronze brace on his right leg; he leans on a long-handled hammer when he stands.

Scene: After a small fire. A charred ledger lies on a stone table. The Newcomer and Mnemosyne have fetched a chest from a house on the neighbouring hill, seen through the window, and take out an identical, intact ledger. Mnemosyne completes its last lines from a stack of fresh loose sheets. Hephaestus holds an hourglass and measures how long it takes. The mood is businesslike, not desperate: they have practised this often.

No text, letters, numbers, runes that look like writing, logos or watermarks anywhere; tablets and scrolls carry only simple marks or small pictures. No computers, screens, cables or modern clothes. No gore, no nudity. All characters are original designs and must not resemble characters from any film, comic or game.
```

## 27-observability-argus-tower

**Аргус видит весь путь.** Глава: 7.1–7.2: наблюдаемость, SLO.

*Мысль.* Метрика, лог и трасса отвечают на разные вопросы. Вместе они показывают, где застрял заказ.

*Сцена.* Ночь, Аргус на башне над улицей мастерских. По крышам светящейся нитью проходит путь одного заказа: из лавки в
кассу, на склад, к повозке. На складе нить спуталась в клубок: здесь он и застрял. На перилах башни три прибора: водяной
столбик, стопка маленьких записок и катушка с такой же светящейся нитью. Аргус смотрит в трубу прямо на клубок.

*Что есть что:*

* столбик воды — метрика;
* записки — логи;
* светящаяся нить — трасса;
* клубок — медленный шаг.

*Проверить:* нить непрерывна, клубок один; три прибора различимы.

*Подпись в книге:* Восемнадцать журналов скажут, что всё хорошо. Нить покажет, где заказ стоит.

```text
Hand-painted book illustration, dark ink outlines with gouache and light watercolour washes. Limited palette: deep slate blue (#2b3a4a), ember orange (#e8742a), golden yellow (#f6b23c), warm parchment white; signal red or green only where the scene asks for it. Light parchment background that fades to plain paper at the edges, no frame. One clear action in the centre, strong simple silhouettes, few background details, readable at 10 cm width and in greyscale. Warm, calm, slightly humorous mood. A timeless workshop world inspired by ancient Greece, with bronze and gold automata. Landscape format 3:2.

Characters: ARGUS THE WATCHMAN: lean old man in a slate-blue cloak embroidered with many open golden eyes, a small brass spyglass in his hand.

Scene: Night. Argus stands on a tower above a street of workshops. A single glowing thread runs over the roofs and shows the way of one order: from the shop to the cashier, to the storehouse, to the cart. At the storehouse the thread is tangled into a knot. On the railing of the tower stand three instruments: a glass column with water, a pile of small notes, and a spool with the same glowing thread. Argus aims his spyglass right at the knot.

No text, letters, numbers, runes that look like writing, logos or watermarks anywhere; tablets and scrolls carry only simple marks or small pictures. No computers, screens, cables or modern clothes. No gore, no nudity. All characters are original designs and must not resemble characters from any film, comic or game.
```

## 28-incident-one-commander

**Один командует и сам не тушит.** Глава: 8.1–8.2: инциденты и разборы.

*Мысль.* На пожаре важен порядок: один руководит, один чинит, один говорит с людьми, один записывает.

*Сцена.* Три часа ночи, у мастерской горит навес. Паники нет. Гефест стоит на ящике, показывает рукой и сам ведра не держит.
Цепочка треножников передаёт воду одному мастеру, и льёт только он. Гермес у ворот спокойно объясняет дело покупателям.
Мнемосина записывает, что и когда случилось. На стене висит лист с простыми картинками: что делать при пожаре, его достали
заранее.

*Что есть что:*

* Гефест на ящике — руководитель инцидента;
* один мастер с ведром — исполнитель;
* Гермес у ворот — связь с людьми;
* Мнемосина — хронология для разбора;
* лист на стене — runbook.

*Проверить:* у Гефеста руки без ведра; огонь небольшой и под контролем.

*Подпись в книге:* Руководитель не тушит. Поэтому он и видит, что тушить.

```text
Hand-painted book illustration, dark ink outlines with gouache and light watercolour washes. Limited palette: deep slate blue (#2b3a4a), ember orange (#e8742a), golden yellow (#f6b23c), warm parchment white; signal red or green only where the scene asks for it. Light parchment background that fades to plain paper at the edges, no frame. One clear action in the centre, strong simple silhouettes, few background details, readable at 10 cm width and in greyscale. Warm, calm, slightly humorous mood. A timeless workshop world inspired by ancient Greece, with bronze and gold automata. Landscape format 3:2.

Characters: HEPHAESTUS, the master smith: broad-shouldered man of about sixty, short dark beard streaked with grey, soot on his cheeks, kind tired eyes, rolled linen sleeves, long brown leather apron, a bronze brace on his right leg; he leans on a long-handled hammer when he stands. MNEMOSYNE THE SCRIBE: woman of about seventy, silver hair in one long braid, deep blue robe, ink-stained fingers, very straight back. HERMES THE MESSENGER: slim young man, short curly hair, golden-yellow scarf, small wings on his sandals, a letter bag across his chest. GOLDEN TRIPODS: knee-high three-legged golden automata on tiny wheels, each with a small round furnace for a belly; they are identical and move by themselves.

Scene: Three o'clock at night, a small shed roof beside the workshop is on fire. No panic. Hephaestus stands on a crate and directs with his arm; he holds no bucket. A chain of golden tripods passes water to one craftsman, and only he pours. At the gate Hermes calmly explains the matter to customers. Mnemosyne writes down what happens and when. On the wall hangs a sheet with simple pictures of what to do in a fire.

No text, letters, numbers, runes that look like writing, logos or watermarks anywhere; tablets and scrolls carry only simple marks or small pictures. No computers, screens, cables or modern clothes. No gore, no nudity. All characters are original designs and must not resemble characters from any film, comic or game.
```

## 29-chaos-monkey-drill

**Обезьяна в мастерской, вторник, полдень.** Глава: 8.3 «Учения и chaos engineering».

*Мысль.* Сбой устраивают сами, днём и под присмотром, чтобы ночью он никого не удивил.

*Сцена.* Ясный полдень, все на местах. Маленькая весёлая обезьянка в кожаном фартучке выдёргивает пробку у одного треножника,
и тот гаснет. Афина стоит рядом с песочными часами: она сама её пустила. Управляющий уже ведёт замену. Остальные треножники
работают, над трубой ровный дым. На поясе у Афины верёвочка, другой конец которой привязан к обезьянке: опыт можно прервать.

*Что есть что:*

* обезьянка — внесение сбоев, Chaos Mesh;
* полдень и часы — учение по плану;
* верёвочка — условие остановки;
* ровный дым — устойчивое состояние.

*Проверить:* обезьянка озорная, а не злая, и собственного вида; верёвочка от Афины к обезьянке видна.

*Подпись в книге:* Лучше узнать об этом во вторник в полдень, чем в субботу в три часа ночи.

```text
Hand-painted book illustration, dark ink outlines with gouache and light watercolour washes. Limited palette: deep slate blue (#2b3a4a), ember orange (#e8742a), golden yellow (#f6b23c), warm parchment white; signal red or green only where the scene asks for it. Light parchment background that fades to plain paper at the edges, no frame. One clear action in the centre, strong simple silhouettes, few background details, readable at 10 cm width and in greyscale. Warm, calm, slightly humorous mood. A timeless workshop world inspired by ancient Greece, with bronze and gold automata. Landscape format 3:2.

Characters: ATHENA THE ARCHITECT: tall woman of about forty, dark hair pinned up, plain white and slate-blue dress, a pair of bronze compasses in her belt, a small owl on her shoulder. GOLDEN TRIPODS: knee-high three-legged golden automata on tiny wheels, each with a small round furnace for a belly; they are identical and move by themselves. THE STEWARD: a tall friendly bronze automaton with a lantern in one hand and a ring of keys at its belt, smooth oval face with two glowing amber eyes.

Scene: Bright noon, everybody at work. A small cheerful monkey in a tiny leather apron pulls the plug of one golden tripod, which goes out. Athena stands beside it with an hourglass: she let the monkey in herself, and a cord runs from her belt to the monkey's belt so she can stop it. The Steward already brings a replacement. The other tripods keep working and the smoke above the chimney is steady.

No text, letters, numbers, runes that look like writing, logos or watermarks anywhere; tablets and scrolls carry only simple marks or small pictures. No computers, screens, cables or modern clothes. No gore, no nudity. All characters are original designs and must not resemble characters from any film, comic or game.
```

## 30-retrospective-around-embers

**Разговор у остывающего горна.** Глава: часть 9: улучшение; конец книги.

*Мысль.* Работа закончена. Спрашивают не «кто виноват», а «что изменим». Новичок стал своим.

*Сцена.* Поздний вечер, горн догорает. Все сидят кругом на ящиках: Гефест, Афина, Гермес, Мнемосина и Новичок, теперь в таком
же кожаном фартуке. В середине круга лежит погнутый молот, и смотрят на него, а не друг на друга. Новичок держит новую
рукоять: одна мысль, которую завтра попробуют. За открытой дверью тот же порог, что на первом рисунке, и на нём чья-то тень с
сумкой: пришёл следующий.

*Что есть что:*

* погнутый молот в центре — разбор без виноватых;
* новая рукоять — одно действие на завтра;
* фартук Новичка — читатель прошёл весь путь;
* тень на пороге — книга начинается снова.

*Проверить:* Новичок в фартуке, но узнаваем по очкам; дверь та же, что на рисунке 01.

*Подпись в книге:* Одно изменение на завтра. И кто-то новый уже стоит на пороге.

```text
Hand-painted book illustration, dark ink outlines with gouache and light watercolour washes. Limited palette: deep slate blue (#2b3a4a), ember orange (#e8742a), golden yellow (#f6b23c), warm parchment white; signal red or green only where the scene asks for it. Light parchment background that fades to plain paper at the edges, no frame. One clear action in the centre, strong simple silhouettes, few background details, readable at 10 cm width and in greyscale. Warm, calm, slightly humorous mood. A timeless workshop world inspired by ancient Greece, with bronze and gold automata. Landscape format 3:2.

Characters: HEPHAESTUS, the master smith: broad-shouldered man of about sixty, short dark beard streaked with grey, soot on his cheeks, kind tired eyes, rolled linen sleeves, long brown leather apron, a bronze brace on his right leg; he leans on a long-handled hammer when he stands. ATHENA THE ARCHITECT: tall woman of about forty, dark hair pinned up, plain white and slate-blue dress, a pair of bronze compasses in her belt, a small owl on her shoulder. THE NEWCOMER: calm clean-shaven man of about forty-five with round spectacles, slate-blue tunic, a worn leather satchel with rolled drawings; curious, never foolish. HERMES THE MESSENGER: slim young man, short curly hair, golden-yellow scarf, small wings on his sandals, a letter bag across his chest. MNEMOSYNE THE SCRIBE: woman of about seventy, silver hair in one long braid, deep blue robe, ink-stained fingers, very straight back.

Scene: Late evening, the forge glows with embers. Hephaestus, Athena, Hermes, Mnemosyne and the Newcomer, who now wears a leather apron like the master's, sit in a circle on crates. In the middle lies a bent hammer; they look at it, not at each other. The Newcomer holds a new wooden handle. Through the open door, on the same threshold as in the first picture, falls the shadow of a next visitor with a satchel.

No text, letters, numbers, runes that look like writing, logos or watermarks anywhere; tablets and scrolls carry only simple marks or small pictures. No computers, screens, cables or modern clothes. No gore, no nudity. All characters are original designs and must not resemble characters from any film, comic or game.
```

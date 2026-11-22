# Общая карта ВКР

Приоритет — ширина. Сохранены исходные9вариантов,10семейств и21пересекающееся пространство. Это альтернативы, не выбранная тема и не обязательные части одной системы.

**236 ссылок на материалы не означают236идей.** Сохранён точный индекс195записей карты112; добавлена41ссылка на все слои113–120. [Разрешение происхождения](evidence/121-provenance-index-root.json).

## Исходные задачи

| Задача | Что ещё нужно проверить |
|---|---|
| выбор следующей проверки падающего DB integration test. | Причина конкретного падения и улучшение adaptive triage при той же информации не измерены. |
| обоснованность immediate SQL review, включая порядок advice. | Обоснованность humanreview и вред/польза порядка advice, не только passing test или число findings. |
| перенос аналитического scope между представлениями. | Правильный targetscope при grain/mapping/intent, отдельно от открытия/декодирования данных. |
| выбирать неоднозначные links по риску аналитического решения. | Выигрыш аналитического решения от проверки link при том же бюджете; authoritative entity oracle остаётся отдельным. |
| приватный материал заменить пригодным recipient repro. | Recipient воспроизводит нужный symptom, а disclosure policy независимо выполнена; это две проверки. |
| исследовать существенные различия/подмножества результата. | Правильность/полезность найденных различий и fulltask effort против native filters/notebook. |
| импорт определения параметра с локальными исключениями. | Корректный targetbinding/exception semantics, не compilepass/decoded value/совпавшее имя. |
| требование аналитика сопоставить контракту аппроксимации. | Достаточность approximate/incomplete ответа по исходному требованию аналитика; не pagefault/CPU/score. |
| готовность обработки по явной политике/периоду. | Независимая periodcompletion/requiredinputs policy и действие аналитика; freshcache/живойpodнеoracle. |
| сопоставить реальные сущности, отделяя события. | Правильное соответствие сущностей при сохранении occurrence multiplicity. |
| понять изменение популяции/результата. | Верная основа сравнения и объяснение изменения, не просто успешно пересчитанные значения. |
| история соответствия полей через изменения. | Независимое old→newfieldcorrespondence/history, а не decoderoutput agreement. |
| объяснить recorded доступ через доверенные identity links. | Trusted session/principal→appaction links по исходной цели; неизвестное не угадывается. |
| данные для приватного воспроизведения. | Разрешённость раскрытия, symptom preservation и usable recipientbundle отдельно. |
| DB query wait и выбор operational действия. | Правильное operationalдействие по DBwait, реальное прекращение/разблокировка и границы snapshot, не быстрыйserverlessstart. |
| управлять scan budget облачного запроса. | Исходное действие cloudqueryscanbudget: pricingmode/scope/cap/estimate/enforcement раздельны. |
| самостоятельно читать SQL после помощи. | Именно independentreadingtransfer, не assistedwriting/puzzleacceptance/consensus/уверенность. |
| передать цель, допущения и открытые вопросы SQL коллеге. | Коллега независимо продолжает исходную аналитическую работу с верным смыслом, не только открывает данные. |
| зачем SQL существует, кто потребитель и accountable owner. | Originalwhy/owner остаётся неизвестным без соответствующих source/human evidence; codeflowнеbusinesspurpose. |

Новые runtime/network/security варианты часто требуют самостоятельной смены темы. Они не устанавливают смысл полей, приватность, обучение, причину DB-ожидания или назначение старого SQL. [Сверка19задач](evidence/121-original-reconciliation-sol.json).

## Широкие пространства

| Пространство | Актуальная сверка |
|---|---|
| Диагностика инцидентов и эксплуатационная надёжность | PARTIAL:113 даёт задачу связать анализ с flow;118 добавляет модельные проверки сети и crash→patch. Это дополнительные действия расследования, не новый доказанный whole incident-response workflow. |
| Распределённые системы: согласованность, сбои и восстановление | ADJACENT:118Velo рассматривает route/failure scenarios, Quicksand — распределённые ресурсы;119/120 уточняют placement. Новая проверка допустимых consistency histories/recovery outcomes не добавилась. |
| Производительность и управление вычислительными ресурсами | SUBSTANTIAL:115SIEVE,118Quicksand/PageFlex/AFaaS дают разные cache/memory/placement/startup operations.119 предлагает complete colocated-job empirical outcome и network-constrained placement;120 добавляет сильные DCPerf и scheduler-plugins workflows. |
| Автоматизированное тестирование и поиск программных дефектов | PARTIAL:115SAM даёт semantic-interference tests,116предлагает условный SQL4version transfer;118SAN2PATCH использует tests для candidate validation.114network task corpus — другой empirical artifact. |
| AI-assisted code review / verification | ADJACENT:115SAM/118IRIS и SAN2PATCH дают candidate evidence/patches,119/120 — сопровождение native security models. Нового наблюдения человеческого recommendation-review outcome нет. |
| Autonomous agents / research and tool orchestration | ADJACENT:115DialogLab/117artifact предоставляют author/rehearse conversational interaction;116переносит это в migration rehearsal. Это репетиция, не завершённая arbitrary tool-agent job. |
| Learning / developer understanding | RETAINED:114Peer→independent outcome возвращает широкую empirical постановку.115–120не добавляют прямого нового материала про самостоятельный reading transfer. |
| Collaborative software / knowledge work | PARTIAL:116репетиция consumer migration меняет человеческий runbook;115SAM — взаимодействие изменений,116AnyBlox — читаемая data attachment. Это разные части совместной работы. |
| PRIVACY-SECURITY-DATA-RELEASE | NO_DIRECT_NEW_COVERAGE:116/117AnyBlox делает данные читаемыми, но не безопасными к раскрытию. Никакого нового privacy release guarantee113–120не добавлено. |
| DATA-DISCOVERY-INTEGRATION-QUALITY | PARTIAL:114data-program возвращает PBE/SQL/ETL preparation;115–117AnyBlox добавляет physical decoding/interoperability. Source selection/identity/unit/meaning исходной задачи остаются отдельными. |
| SCIENTIFIC-EVIDENCE-SYNTHESIS-REPRODUCIBILITY | ADJACENT_ONLY:116instrument authoring касается получения новых research observations, AnyBlox — чтения attachment. Это не новый literature screening/claim support/reproduction whole workflow. |
| INTERACTIVE-PROGRAMMING-ACCESSIBILITY | SUBSTANTIVE_ADJACENT_AUTHORING:115DynaVis command→persistent control, DialogLab scenario→rehearsable interaction;116instrument/coordination runbook transfer. Interaction changes concrete artifact, не summary. |
| Компиляторы, языковые инструменты и предметные языки | ADJACENT:115CutTool graph cuts, AnyBlox Wasm decoder и SAM revision analysis дают compiler/toolchain-related operations. Они не заменяют исходный DSL semantic model/frontend/backend workflow. |
| Хранение данных, индексы и физическая организация | SUBSTANTIAL_COMPONENTS:114physical copy layout revisits111Rechunker;115SIEVE cache policy и AnyBlox self-decoding dataset;116cache/attachment transfers,117artifact readiness. |
| Потоковая обработка и инкрементальные вычисления | DIRECT_TASK_PARTIAL_METHOD:113Pinot late/out-of-order partial-upsert задача показала требуемый updated state и условные alternatives.116bounded cache и118Quicksand pipeline — соседние operations. |
| Разбор сетевого взаимодействия и ошибок протокола | TWO_LAYERS:113flow investigation direct task и114corpus design сохраняют исходную protocol-understanding цель.118Velo/119placement/120scheduler добавляют adjacent planning/feasibility, не замену анализа обмена. |
| Проверка и исправление уязвимостей веб-приложения | SUBSTANTIAL:113ZAP alert validation actualtask;118IRIS models→paths и SAN2PATCH logs→candidate patch;119models maintenance при APIchange;120native CodeQL wholeworkflow/material route. |
| Проверка происхождения сборки и её компонентов | DIRECT_TASK:113gh attestation digest/lockfile use спрашивает пригодный release-consumption verification workflow.115–120не дают нового доверенного build provenance method. |
| От чужого репозитория к первой проверенной рабочей задаче | NO_DIRECT_TASK_CLOSURE:117README/build prerequisites уточняют доступность отдельных инструментов;116tool specialization — соседний deployment artifact. Новый onboarding outcome не наблюдался. |
| Управляемое изменение множества потребителей API | PARTIAL_WITH_CONCRETE_ARTIFACT:116rehearsed consumer runbook,115SAM/116interference tests и119/120native security-model patch при APIevolution. Эти результаты дополняют техническую consumer migration. |
| Когда инструмент действительно помогает команде и остаётся в работе | DIRECT_REVISITS:113Ruff incrementaladoption и Google rule feedback ownership сохраняют исходную teamtool task;114checklifecycle empirical design.119/120models maintenance добавляет специализированный rule/model artifact. |

[Полная сверка21пространства](evidence/121-macro-reconciliation-sol.json) сохраняет готовые конкуренты и неподходящие переносы. Исходные17групп чтения также сохранены без изменений.

## Новые слои материалов

| Цикл | Материал | Число ссылок |
|---|---|
| 113 | [source task accounts, including historical revisits](task-expansion-113.json) | 6 |
| 114 | [deduplicated authored outcome clusters](constructive-breadth-114.json) | 5 |
| 115 | [bounded primary operation readings](recent-research-115.json) | 6 |
| 116 | [authored unexecuted transfers](material-transfers-116.json) | 6 |
| 117 | [artifact documentation screens](ready-artifacts-117.json) | 6 |
| 118 | [bounded primary systems/security readings](systems-breadth-118.json) | 6 |
| 119 | [authored thesis-scale alternatives](thesis-concepts-119.json) | 3 |
| 120 | [ready workflow/material screens](concept-ready-workflows-120.json) | 3 |

## Границы доказательств

Документированный метод, доступный репозиторий, конкретный вход/ожидаемый выход, собственный запуск и измеренная польза — разные уровни. В113–121новых запусков нет. Сохранённые074результаты — конечные авторские fixtures, не исследование участников или работа новых систем. [Сверка доказательств](evidence/121-evidence-reconciliation-sol.json).

Готовые DCPerf, network-aware scheduling и CodeQL существенно покрывают последние концепции. Это оставляет варианты reuse, инженерной интеграции и эмпирического исследования. Новый алгоритм не обязателен; научная новизна и собственная польза не установлены. Авторские контролируемые задачи допустимы при независимых ожиданиях.

[JSON всей карты](thesis-landscape-121.json), [проверка сохранности](evidence/121-retention-review-root.json), [свежая сверка sourceHEAD](evidence/121-source-checkpoint-root.json). Основной проект не изменён.

## Продолжение

Следующий проход возвращается к широким задачам передачи данных, самостоятельной работы/доступности и продолжения исследования. Для каждой нужен конкретный завершённый результат и полноценный готовый workflow; прежние пространства остаются открыты.

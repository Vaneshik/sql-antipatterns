# Карта направлений ВКР

Обзор разных законченных задач. Исходные9 вариантов и10 семейств сохранены;21 широкое пространство ниже служит навигацией. Направления не ранжированы.

| Направление | Что должно получиться | Возможный вклад ВКР |
| --- | --- | --- |
| Диагностика инцидентов и эксплуатационная надёжность | Вернуть сервис в рабочее состояние. | Инструмент расследования или сравнение полного труда. |
| Распределённые системы: согласованность, сбои и восстановление | Выбрать и проверить гарантии реплик при отказах и восстановлении. | Инженерия восстановимого процесса. |
| Производительность и управление вычислительными ресурсами | Выполнить нагрузку при заданных SLO, стоимости и ограничениях ресурсов. | Управление ресурсами либо эмпирика полной работы. |
| Автоматизированное тестирование и поиск программных дефектов | Найти и исправить программный дефект. | Корпус или инструмент полного исправления. |
| AI-assisted code review / verification | Принять или исправить изменение кода. | Интеграция либо эмпирика конечного review. |
| Autonomous agents / research and tool orchestration | Довести делегированную работу до результата. | Human-agent workflow или исследование разделения труда. |
| Learning / developer understanding | Самостоятельно решить новую инженерную задачу. | Учебный продукт/материалы и исследование переноса. |
| Collaborative software / knowledge work | Создать совместный пригодный артефакт. | Collaborative authoring или эмпирика процесса. |
| PRIVACY-SECURITY-DATA-RELEASE | Выпустить полезные данные с заданной защитой. | Продукт контролируемого data release. |
| DATA-DISCOVERY-INTEGRATION-QUALITY | Найти и подготовить пригодные данные. | Поиск/интеграция либо корпус качества. |
| SCIENTIFIC-EVIDENCE-SYNTHESIS-REPRODUCIBILITY | Получить проверяемый исследовательский вывод. | Исследовательский инструмент/корпус/эмпирика. |
| INTERACTIVE-PROGRAMMING-ACCESSIBILITY | Самостоятельно создать или изменить структуру. | Доступный интерфейс или authoring corpus. |
| Компиляторы, языковые инструменты и предметные языки | Создать пригодный язык и инструменты для написания, исполнения и сопровождения программ. | Языковой инструмент или empirical integration. |
| Хранение данных, индексы и физическая организация | Хранить и обслуживать данные с нужными свойствами. | Storage engineering либо сравнение полного workload. |
| Потоковая обработка и инкрементальные вычисления | Менять stateful обработку без нарушения выбранного контракта. | Инженерия миграции или материалы сравнения. |
| Разбор сетевого взаимодействия и ошибок протокола | Разобраться в сетевом взаимодействии либо подготовить и проверить сетевое изменение. | Сетевой продукт/интеграция/эмпирика. |
| Проверка и исправление уязвимостей веб-приложения | Исправить приложение при заданной модели угроз. | Developer workflow либо независимые материалы. |
| Проверка происхождения сборки и её компонентов | Выпустить набор и принять полученный artifact. | Release engineering либо исследование consumer trust. |
| От чужого репозитория к первой проверенной рабочей задаче | Из чужого репозитория дойти до первой самостоятельной проверенной задачи. | Onboarding/recovery продукт либо эмпирика. |
| Управляемое изменение множества потребителей API | Изменить API/платформу и сохранить нужные consumer outcomes. | Миграция или корпус законченных изменений. |
| Когда инструмент действительно помогает команде и остаётся в работе | Внедрить полезный инструмент и сопровождать его. | Эмпирика adoption/maintenance либо engineering. |

Готовое решение и границы сравнения по каждому направлению:

- **Диагностика инцидентов и эксплуатационная надёжность** — Grafana/Sage и SRE с экспериментами. 136/137: диагностика и interventions; 172Argus только смежная отладка. Нет новых incident traces и измеренного восстановления.
- **Распределённые системы: согласованность, сбои и восстановление** — Распределённая система + Jepsen workloads/checkers и эксперт; Temporal/Argo для отдельной задачи durable orchestration. 166 scheduling и167PoWER — смежные модели прогресса/локального crash recovery;169/171ReaR восстанавливает машину, не consistency нескольких реплик. Нужны independently заданные consistency/application invariants и допустимые сбои; новых distributed runs нет.
- **Производительность и управление вычислительными ресурсами** — Подходящие native Kubernetes/Karpenter/Autothrottle и эксперт; для build workflow — wrapper/Ninja pools/-j и OS controls. 170RESOURCE-SAFE-BUILDS — прямой отдельный workload;165/166 progress scheduling не всё resource management. Одинаковые SLO/workloads/права настройки; cgroups не гарантируют завершение. Нет новых измерений.
- **Автоматизированное тестирование и поиск программных дефектов** — Полные Coyote/подходящий stateful fuzzer/property-testing workflow, reset/oracles, debugger и разработчик. 167SWE-smith даёт execution-filtered task generation;172Argus — локализация trait-errors.167PoWER — formal crash verification, смежный assurance donor. Локализация не исправление; generated spec не независимый oracle.
- **AI-assisted code review / verification** — Native analyzer/CodeQL custom models и reviewer. 169tool adoption прямо; 172Argus только adjacent. Нужны независимые defects/решения; source studies не наша польза.
- **Autonomous agents / research and tool orchestration** — Полный Magentic-UI; для науки co-scientist и эксперт. 172Magentic прямо для web; 167IRIS для research. Simulated GAIA не human trial; takeover уже native; installs неизвестны.
- **Learning / developer understanding** — Полный Exercism и наставник. 169mentor прямо о контексте; 171learning — гипотеза. Запрос не доказывает проблему переноса; нет ответов учеников/нашей study.
- **Collaborative software / knowledge work** — Редактор с review/CRDT и команда. 164Peritext; 172co-writing — прямое письмо, не shared-editing trial. Текстовая сходимость не согласие; нужна независимая цель команды.
- **PRIVACY-SECURITY-DATA-RELEASE** — OpenDP/Anonymizer/DataSHIELD и privacy expert. 168privacy прямо; 172Omniglot только adjacent isolation. Нужны policy/threat model и utility oracle; masked data не privacy proof.
- **DATA-DISCOVERY-INTEGRATION-QUALITY** — Полный DataScout и data expert; интеграционные инструменты. 172DataScout прямо; 167document pipelines смежны. Promising inspection не downstream success/recall; task labels нужны отдельно.
- **SCIENTIFIC-EVIDENCE-SYNTHESIS-REPRODUCIBILITY** — Whole co-scientist; STORM для обзора; Quarto/MARTE для соответствующих работ. 167IRIS; 171question turn — proposal; 172co-writing только авторинг. Нужны независимые expectations; agent ratings не truth; native уже меняет brief.
- **INTERACTIVE-PROGRAMMING-ACCESSIBILITY** — Для authoring — полные Umwelt/A11yBoard; для change review — Diffscriber; Arboretum для structural understanding, с AT expert. 166Diffscriber непосредственно changes/feedback;164Arboretum поддерживает структуры, но preview-only evaluation не authoring trial;169 contextual activity. Arboretum8 preview-only не authoring study; совместимость AT/наша польза неизвестны.
- **Компиляторы, языковые инструменты и предметные языки** — Полные MLIR/LLVM/Xtext/Truffle и IDE/LSP с compiler expert, по поддержанному стеку. 172Argus прямо диагностирует trait inference как частную tool задачу. Omniglot — FFI reuse, FeatureIDE — product variability: смежные donors, не полное создание toolchain. Trait localization не полная интеграция; runtime/threat assumptions остаются.
- **Хранение данных, индексы и физическая организация** — Native DB/storage/index tools и DBA. 167Quake прямо adaptive index;169lifecycle/170migration прямо задачи. Нужны workloads и допустимая retention; нет новых наших DB runs.
- **Потоковая обработка и инкрементальные вычисления** — Native checkpoint/stop-resume/Falcon и stream expert. 131–134 прямо;170search-index update смежен. Placement не schema evolution; broker/determinism/capacity assumptions; domain runs отсутствуют.
- **Разбор сетевого взаимодействия и ошибок протокола** — Полный packet/trace investigation с network expert; для configuration — netlab/Batfish/CEGS с теми же requirements. 170remote appliance service и172CEGS расширяют разные config/service задачи; не заменяют protocol/traffic investigation. CEGS generated requirements не независимая истина; нет deployment/traffic.
- **Проверка и исправление уязвимостей веб-приложения** — CodeQL custom models/tests и security expert. 118–120 прямо;172Omniglot adjacent memory isolation. Taint finding не exploit/security proof; независимые expected flows нужны.
- **Проверка происхождения сборки и её компонентов** — Release Please/Changesets; gh attest/SLSA и эксперт. 170оба новых эпизода прямо;160SLSA known. Подпись не semantic truth; Helm path solved; extension/PR не проверены.
- **От чужого репозитория к первой проверенной рабочей задаче** — Dev Containers/Codespaces, IDE/code search, native tasks/tests/CI, onboarding guide и наставник. 168SPACE168-07 /W168-DEVELOPER-FIRST-TASK — прямой onboarding обзор.169restore/171ReaR reconstruction только смежны; восстановленная машина не первая задача в коде. Нужны реальные или контролируемые first-task jobs и независимые результаты; окружение само не понимание, наш новый onboarding trial отсутствует.
- **Управляемое изменение множества потребителей API** — Полный подходящий OpenRewrite/codemod/semantic patch workflow, consumer build/tests/review и эксперт. 169dependency migration прямо относится к API transition;170DB platform migration и171FeatureIDE product family — смежные цели, не direct API-consumer coverage. FeatureIDE whole variability core известен, но не замена API rollout. Consumer behavior/oracle и применимость преобразований задаются отдельно.
- **Когда инструмент действительно помогает команде и остаётся в работе** — Native gradual rollout/baseline, владельцы правил и команда. 169gradual adoption прямо; root169METR/Google — bounded source evidence. Источник не наш retention study; нужны team outcomes и полная стоимость.

Исходные цели:

- **THESIS-DB-TEST-TRIAGE** — Сохранён: выбор следующей проверки падающего DB integration test. 165/166 дают редактирование контракта по контрпримеру; Argus172 — другой debugger job. Выбор следующей проверки DB test не проверен.
- **THESIS-REVIEW-DECISION-ORDER** — Сохранён: обоснованность immediate SQL review, включая порядок advice. Buf169/Argus172 усиливают готовые диагностику и внедрение, не review одного SQL совета. Порядок advice и правильность immediate решения остаются отдельной инженерной/эмпирической темой..
- **CONTEXT-TRANSFER** — Сохранён: перенос аналитического scope между представлениями. 165/166 возвращают совместные структурные представления;171 — другие jobs. Перенос scope/grain между SQL views не реализован.
- **DECISION-LINK-REVIEW** — Сохранён: выбирать неоднозначные links по риску аналитического решения. Нового direct linking coverage нет; DataScout172 ищет datasets, не выбирает entity links. Нужны независимые links и влияние на решение.
- **SANITIZED-REPRO** — Сохранён: приватный материал заменить пригодным recipient repro. Recovery169/171 возвращает окружение; privacy168 выпускает статистику. Ни то ни другое не сохраняет private symptom для recipient.
- **RESULT-EXPLORATION** — Сохранён: исследовать существенные различия/подмножества результата. DataScout172 — выбор источника; authorized search169/171 — доступная выдача. Exploration результата SQL не закрыта.
- **QUERY-ADAPTATION** — Сохранён: импорт определения параметра с локальными исключениями. Product variants169/171 и migration170 усиливают готовые configuration workflows. Локальный импорт параметра с overrides не равен полной migration.
- **PARTIAL-RESULT-SUFFICIENCY** — Сохранён: требование аналитика сопоставить контракту аппроксимации. ANN167 имеет иной recall contract; быстрота поиска не аналитическая достаточность. Нужны declared approximation requirements.
- **REPORT-INPUT-READINESS** — Сохранён: готовность обработки по явной политике/периоду. Durable progress165/166 и recovery169 относятся к исполнению/восстановлению. Declared period completion не выводится из свежести/backup.
- **BREADTH-ENTITY** — Сохранён: сопоставить реальные сущности, отделяя события. Authorized search169/171 проверяет права уже заданных objects, не их реальную identity. Entity/event truth не появилась.
- **BREADTH-DRIFT** — Сохранён: понять изменение популяции/результата. Data lifecycle169 и platform migration170 меняют состав/историю; это не объяснение drift. Population basis и смысл изменения надо задать.
- **BREADTH-FIELD-IDENTITY** — Сохранён: история соответствия полей через изменения. CEGS172 сопоставляет роли устройств; product configuration171 — другой identity scope. История old→new полей не восстановлена.
- **BREADTH-AUDIT** — Сохранён: объяснить recorded доступ через доверенные identity links. Binary provenance170 и authorization169 не устанавливают человека за recorded access. Доверенные actor/session links нужны отдельно.
- **BREADTH-SANITIZE** — Сохранён: данные для приватного воспроизведения. Privacy168 не symptom-preserving sanitization; Omniglot172 изолирует память, не данные repro. Нужны отдельные privacy/utility/replay требования.
- **BREADTH-WAIT** — Сохранён: DB query wait и выбор operational действия. Incident168 и build pressure170 расширяют operational jobs, но не DB query wait. Native DB wait facts/действие по-прежнему нужны.
- **BREADTH-BUDGET** — Сохранён: управлять scan budget облачного запроса. Resource scheduling165/166 и build170 считают иные ресурсы, чем cloud query scan cap. One-query/rolling budget и pricing scope не заменены.
- **BREADTH-LEARNING** — Сохранён: самостоятельно читать SQL после помощи. Mentor171 и structural explanation165 возвращают обучение; Argus172 измеряет также localization. Самостоятельное чтение нового SQL не доказано.
- **BREADTH-HANDOFF** — Сохранён: передать цель, допущения и открытые вопросы SQL коллеге. Совместное explanation165/166 и co-writing172 меняют другие предметы передачи. SQL purpose/assumptions/open questions recipient ещё надо проверить.
- **BREADTH-LEGACY** — Сохранён: зачем SQL существует, кто потребитель и accountable owner. Legacy168 и library reuse172 помогают менять/подключать код, не выяснять зачем старый SQL. Purpose, consumer и accountable owner остаются неизвестны без источника.

Источники, контексты и наши предложения учитываются отдельно.532 координаты происхождения включают разные типы записей; это не532 идеи. Из последних165–172 добавлены72 записи без повторного счёта вложенных предложений.166–167 включены ретроспективно; их узкий поиск не возобновлялся.

Практические результаты допустимы в форме инструмента, интеграции, корпуса или сравнительного исследования. Новизна и польза авторских предложений пока не установлены. Сравнение должно учитывать полный готовый процесс с экспертом, те же требования и все затраты.

[Обзор задач168](breadth-directions-168.md), [публичные контексты169](broad-contexts-and-competitors-169.md), [инженерные задачи170](engineering-breadth-170.md), [концепции171](broad-thesis-concepts-171.md), [разные первичные работы172](broad-primary-and-ideas-172.md).

[Полная карта JSON](thesis-landscape-173.json), [сверка исходных целей](evidence/173-original-goals-sol.json), [исправленный обзор21 направлений](evidence/173-reader-review-root.json), [аудит происхождения](evidence/173-provenance-audit-sol.json), [точный индекс](evidence/173-provenance-index-root.json), [проверка сохранения](evidence/173-retention-review-root.json).

Проверены хеши75 файлов материалов и архиваMARTE; это не повторный запуск экспериментов. Исторические результаты и ограничения запусков сохранены в полной карте164. Новых предметных запусков и исследования участников в173 не было.

Следующий шаг: Широкий проход174: три Sol параллельно сравнивают разные законченные задачи, по2–3пространства на агента, без углубления в ближайшие статьи172. Сначала цель/пользователь/возможный результатВКР, затем полное готовое решение и известные пересечения. Выход — компактное сравнение разных направлений и возможных инженерных, эмпирических или исследовательских вкладов; без обязательной пары статей, микрофикстур и заранее выбранного победителя.

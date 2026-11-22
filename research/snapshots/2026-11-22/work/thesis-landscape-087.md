# Широкая карта ВКР — 087

Карта снова охватывает разные задачи, а не три последних механизма. Это группы для сравнения, без рейтинга и выбранной темы. Связь с текущим SQL-проектом указана отдельно от интересности направления.

Готовый метод позволяет заимствовать реализацию и поставить инженерный или эмпирический вопрос. Он не подтверждает новый алгоритм. Отсутствие готового датасета не исключает тему: допустимы авторские задачи с заранее и независимо заданными требованиями.

## Задачи и возможный вклад

### В текущем SQL-проекте

| Направление и результат | Что уже можно заимствовать | Что остаётся проверить |
|---|---|---|
| **Понять SQL и проверить совет**. Самостоятельно прочитать новый запрос; отдельно — решить, применим ли текущий совет. | SQL-Tutor, контрастные объяснения, human-first review. | Два разных эмпирических вопроса: перенос навыка и качество немедленного решения. Участников пока нет. |
| **Проверить пределы и полезность анализатора**. Выбрать ручную проверку непокрытого аспекта; отдельно — измерить предложенный вариант. | Eva/status navigation; pganalyze Workbooks. | Интеграция и оценка действий пользователя. В текущем UI уже есть ограничения; отсутствие находок не доказывает полноту. |
| **Развивать и внедрять набор правил**. Принимать изменения правил и постепенно вводить анализатор в существующий проект. | RuleTester/Jest, Sonar new-code gates, Ruff suppression, StaticTracker. | Инженерная адаптация и оценка сопровождения; не новый matcher/ratchet. Запрос Ruff не равен подтверждённому SQL-внедрению. |

### Рядом с SQL и аналитикой

| Направление и результат | Что уже можно заимствовать | Что остаётся проверить |
|---|---|---|
| **Исследовать результаты и работать невизуально**. Выбрать следующий полезный запрос; отдельно — получить доступ к структуре и данным без зрения. | Фасеты, MMR, фильтры; доступная таблица и текстовое представление. | Вопросы интерфейса и эмпирической пользы. Доступность grid подтверждает иной объём задачи, чем потребность в семантическом озвучивании плана. |
| **Переносить аналитический контекст**. Перенести фильтры, параметры, запрос или версию метрики с сохранением заявленной цели. | Tableau actions, CUE, SQL translators, dbt model versions. | Инженерная приёмка и оценка ошибок переноса. Контекст, диалект и бизнес-версия остаются разными решениями. |
| **Расследовать сбой и подготовить воспроизведение**. Выбрать диагностическое действие; отдельно — уменьшить пример, сохранив симптом и допустимое раскрытие. | Runbooks/DiagDBench, SQLreduce/ddmin, Anonymizer. | Интеграция и эмпирическая оценка. Меньший пример не гарантирует приватность или найденную причину. |
| **Проверять смысл данных и качество цепочки**. Выбрать сопоставимую популяцию, проверить identity links или downstream-агрегат. | Datafold/Evidently, Splink/Roomba/QDA, MOAR. | Три разных контракта результата. Совпавший count не доказывает правильный набор записей; конечные авторские примеры не измеряют пользу. |
| **Управлять стоимостью, ожиданием и готовностью**. Выбрать допустимый расход, приближённый ответ или период входных данных. | BigQuery limits/quotas, AQP/HAC, Airflow/Dagster checks. | Готовые механизмы плюс спецификация политики и её оценка. Разные обещания: деньги, точность, свежесть, завершение обработки. |
| **Передавать работу и восстанавливать её смысл**. Коллега или автор после перерыва продолжает работу с нужными правами и происхождением решений. | Documents/notebooks, provenance/Trrack, lineage/history, audit receipts, Iceberg IDs. | Инженерный или эмпирический вклад. Usage не доказывает назначение; одинаковый журнал не устанавливает автора; невнесённое обоснование не восстанавливается автоматически. |

### Существенная смена формулировки

| Направление и результат | Что уже можно заимствовать | Что остаётся проверить |
|---|---|---|
| **Согласовывать изменение общих артефактов**. Перенести рабочий набор или принять параллельные/совместимые изменения для разных потребителей. | Native copy/move, Node-RED extraction/rewiring, Revapi, semantic merge. | Возможна адаптация и исследование процесса. Shared template не shared execution; отсутствие истории не разрешает угадать sync. |
| **Строить и повторять вычислительную работу**. Получить рабочее окружение, пересобрать зависимости или выбрать проверку нестабильного DB-теста. | DevContainers, Snakemake/build DAGs, Nominal Adapton, iDFlakies/CANNIER, Sourcegraph. | Разные инженерные и эмпирические задачи. Контролируемые авторские сценарии с независимо заданным oracle допустимы; отсутствие production dataset не исключает ВКР. |
| **Совместно работать с AI**. Создать преобразование/критерии, параметризовать рутину, распределить задачи или дождаться внешнего ответа. | DataFormulator, Morpheus/Foofah, LLooM, Delegate/RPA, allocation interfaces, LangGraph interrupts. | Готовые компоненты для заимствования; авторство, делегирование, синтез и ожидание имеют разные результаты. Новый алгоритм пока не обоснован. |
| **Выбирать исследование и объяснение**. Выбрать следующую дорогую пробу или проверить причинное объяснение. | BoTorch, DoWhy, Alloy. | Открытый перенос в конкретную задачу и оценку решений. Acquisition function уже известна; refutation tests не доказывают причинность. |
| **Изменять работающую систему безопасно**. Выбрать consistency contract, rollout/recovery action, изменение доступа, доверенный артефакт или смену credentials. | Quelea/MongoDB matrix, Argo Rollouts, Velero, Access Analyzer, Cosign, Vault, Unleash. | Разные системные контракты и готовые методы. Возможны адаптация и оценка; это отдельные формулировки ВКР, не функции SQL-плагина по умолчанию. |

## Процесс исследования

ASReview, Scite и ResearchRabbit — готовые опоры для отбора, проверки цитирований и поиска связанных работ. Их применение само по себе не создаёт новую тему ВКР.

## Границы доказательств

В 074 выполнены конечные авторские SQL/Python-примеры; участников и измерения человеческой пользы нет. В 081 и 086 прочитаны готовые методы и скорректированы заявки на новизну, исполнения методов не было. Запросы 082 подтверждают существование отдельных задач в указанном контексте, но не распространённость проблемы или актуальное отсутствие решения. Текущий SQL UI уже сообщает об ограничениях анализа.

## Следующий широкий поиск

Три независимые ветки: координация длительной human–AI работы; выбор исследования и объяснения; намеренное изменение совместных артефактов для разных потребителей. Для каждой — разные задачи, первоисточники и готовые способы работы. Продолжение SQL-микрокейсов или реализация последних трёх гипотез не назначены автоматически.

## Следы исходных вариантов

72 записи происхождения — не72 новые темы. Сохранены исходные9 вариантов,10 семейств,6 контекстов,6 исходов075,21 донор078–079,7 формулировок080 (включая историческую),6 запросов082,4 возможностей083 и3 гипотезы085. Контексты, продублированные в реестре, считаются ссылками на те же записи. Подробные актуальные границы — в [разборе ранних вариантов](evidence/087-original-landscape-review.json), [разборе исходов и возможностей](evidence/087-task-outcome-reconciliation.json), [индексе доноров и запросов](evidence/087-donor-demand-index.json). Машиночитаемая карта: [JSON](thesis-landscape-087.json).

| ID | Название | Источник |
|---|---|---|
| `THESIS-DB-TEST-TRIAGE` | Контекстно-ориентированный выбор проверок при диагностике нестабильных интеграционных тестов с базой данных | [thesis-options.json:options](thesis-options.json) |
| `THESIS-REVIEW-DECISION-ORDER` | Влияние порядка предъявления рекомендаций на обоснованность решений при совместном SQL review | [thesis-options.json:options](thesis-options.json) |
| `CONTEXT-TRANSFER` | Объяснимый перенос аналитического контекста между представлениями данных | [thesis-options.json:options](thesis-options.json) |
| `DECISION-LINK-REVIEW` | Приоритизация проверки неоднозначных связей данных по риску изменения аналитического решения | [thesis-options.json:options](thesis-options.json) |
| `SANITIZED-REPRO` | Task-preserving sanitized reproduction | [thesis-options.json:options](thesis-options.json) |
| `RESULT-EXPLORATION` | Diverse result exploration | [thesis-options.json:options](thesis-options.json) |
| `QUERY-ADAPTATION` | Перенос определения параметра с локальными исключениями | [thesis-options.json:options](thesis-options.json) |
| `PARTIAL-RESULT-SUFFICIENCY` | Соответствие требования аналитика контракту аппроксимации | [thesis-options.json:options](thesis-options.json) |
| `REPORT-INPUT-READINESS` | Объяснение готовности обработки по явной политике | [thesis-options.json:options](thesis-options.json) |
| `BREADTH-ENTITY` | Сопоставление реальных сущностей | [breadth-register.json:families](breadth-register.json) |
| `BREADTH-DRIFT` | Изменение популяции данных и результата | [breadth-register.json:families](breadth-register.json) |
| `BREADTH-FIELD-IDENTITY` | Историческая идентичность полей при изменении схемы | [breadth-register.json:families](breadth-register.json) |
| `BREADTH-AUDIT` | Атрибуция доступа по audit records | [breadth-register.json:families](breadth-register.json) |
| `BREADTH-SANITIZE` | Данные для приватного воспроизведения | [breadth-register.json:families](breadth-register.json) |
| `BREADTH-WAIT` | Выбор действия при ожидании запроса | [breadth-register.json:families](breadth-register.json) |
| `BREADTH-BUDGET` | Бюджет сканирования облачного запроса | [breadth-register.json:families](breadth-register.json) |
| `BREADTH-LEARNING` | Обучение самостоятельному чтению SQL | [breadth-register.json:families](breadth-register.json) |
| `BREADTH-HANDOFF` | Передача цели и допущений SQL коллеге | [breadth-register.json:families](breadth-register.json) |
| `BREADTH-LEGACY` | Поиск назначения, потребителя и владельца legacy SQL | [breadth-register.json:families](breadth-register.json) |
| `CONTEXT-ACCESS-COLLABORATION` | Передача аналитического артефакта получателю с другими правами | [thesis-options.json:exploratory_contexts_066](thesis-options.json) |
| `CONTEXT-SQL-PORTABILITY` | Приёмка переноса запроса между окружениями и диалектами | [thesis-options.json:exploratory_contexts_066](thesis-options.json) |
| `CONTEXT-METRIC-EVOLUTION` | Выбор версии бизнес-метрики для разных целей отчёта | [thesis-options.json:exploratory_contexts_066](thesis-options.json) |
| `CONTEXT-ACCESSIBLE-UNDERSTANDING` | Невизуальная работа с SQL и структурой плана | [thesis-options.json:exploratory_contexts_067](thesis-options.json) |
| `CONTEXT-CONCURRENT-QUERY-EDITS` | Согласование параллельных SQL-правок | [thesis-options.json:exploratory_contexts_067](thesis-options.json) |
| `CONTEXT-ANALYSIS-RESUMPTION` | Возвращение к собственным аналитическим решениям | [thesis-options.json:exploratory_contexts_067](thesis-options.json) |
| `THESIS-INDEPENDENT-SQL-UNDERSTANDING` | Контрастное объяснение SQL и самостоятельный перенос навыка чтения запросов | [thesis-portfolio-075.json:cards](thesis-portfolio-075.json) |
| `THESIS-SQL-RECOMMENDATION-REVIEW` | Обоснованность решений при проверке SQL-рекомендаций в редакторе | [thesis-portfolio-075.json:cards](thesis-portfolio-075.json) |
| `REPRO` | Подготовка воспроизводимого отчёта о SQL или клиентском сбое с сохранением симптома | [thesis-portfolio-075.json:cards](thesis-portfolio-075.json) |
| `INVESTIGATE` | Расследование состояния БД без незаметной подмены смысла рабочей нагрузки | [thesis-portfolio-075.json:cards](thesis-portfolio-075.json) |
| `P-POPULATION` | Выбор основания сравнения аналитических данных под вопрос пользователя | [thesis-portfolio-075.json:cards](thesis-portfolio-075.json) |
| `P-DOWNSTREAM-QUALITY` | Проверка качества цепочки «документы → записи → аналитический агрегат» | [thesis-portfolio-075.json:cards](thesis-portfolio-075.json) |
| `D78-REPOSITORY-NAVIGATION` | Найти реализацию пользовательского действия в незнакомом наборе репозиториев | [breadth-reset-078.json:directions](breadth-reset-078.json) |
| `D78-API-RELEASE-COMPATIBILITY` | Понять, кому помешает новый выпуск библиотеки | [breadth-reset-078.json:directions](breadth-reset-078.json) |
| `D78-FIRST-WORKING-ENVIRONMENT` | Довести новый checkout до рабочего окружения без неявных ручных шагов | [breadth-reset-078.json:directions](breadth-reset-078.json) |
| `D78-FEATURE-FLAG-RETIREMENT` | Завершить rollout и убрать временный feature flag вместе со старой веткой кода | [breadth-reset-078.json:directions](breadth-reset-078.json) |
| `SCIENTIFIC-WORKFLOW` | Пересобирать только затронутые части вычислительного анализа | [breadth-reset-078.json:directions](breadth-reset-078.json) |
| `EXPERIMENT-DESIGN` | Распределять ограниченный бюджет между дорогими вариантами настройки | [breadth-reset-078.json:directions](breadth-reset-078.json) |
| `CAUSAL-ANALYSIS` | Проверять устойчивость причинного вывода из аналитической таблицы | [breadth-reset-078.json:directions](breadth-reset-078.json) |
| `MODEL-EXPLORATION` | Находить противоречивые или слишком слабые требования к модели данных | [breadth-reset-078.json:directions](breadth-reset-078.json) |
| `H78-AUTHOR` | Выразить желаемую визуализацию, не описывая всё одним промптом | [breadth-reset-078.json:directions](breadth-reset-078.json) |
| `H78-AUTOMATE` | Превратить собственную демонстрацию рутины в редактируемую автоматизацию | [breadth-reset-078.json:directions](breadth-reset-078.json) |
| `H78-DELEGATE` | Настроить границу делегирования AI до выполнения работы | [breadth-reset-078.json:directions](breadth-reset-078.json) |
| `H78-CONCEPTS` | Создать рабочую систему категорий для ещё неструктурированного корпуса | [breadth-reset-078.json:directions](breadth-reset-078.json) |
| `SEC79-POLICY-CHANGE` | Проверить, какое новое право появится после изменения IAM-политики | [breadth-comparison-079.json:directions](breadth-comparison-079.json) |
| `SEC79-SOFTWARE-ARTIFACT-TRUST` | Решить, можно ли использовать полученный бинарный артефакт от ожидаемого поставщика | [breadth-comparison-079.json:directions](breadth-comparison-079.json) |
| `SEC79-CREDENTIAL-LIFECYCLE` | Обновлять и отзывать короткоживущие credentials, не оставляя клиента на старом секрете | [breadth-comparison-079.json:directions](breadth-comparison-079.json) |
| `CONSISTENCY-CONTRACT` | Выбрать гарантии чтения и записи для пользовательского сценария | [breadth-comparison-079.json:directions](breadth-comparison-079.json) |
| `RELEASE-RESILIENCE` | Решить, продолжать ли постепенное развёртывание новой версии | [breadth-comparison-079.json:directions](breadth-comparison-079.json) |
| `RECOVERY-CONTRACT` | Определить, что действительно восстановится из резервной копии | [breadth-comparison-079.json:directions](breadth-comparison-079.json) |
| `SCREEN` | Отбор публикаций для обновляемого обзора | [breadth-comparison-079.json:directions](breadth-comparison-079.json) |
| `CITATION` | Проверка контекста ссылки перед утверждением | [breadth-comparison-079.json:directions](breadth-comparison-079.json) |
| `DISCOVERY` | Поиск соседней литературы вне собственного словаря | [breadth-comparison-079.json:directions](breadth-comparison-079.json) |
| `P80-ANALYSIS-COVERAGE-ACTION` | Показать, какую часть конкретного запроса ещё нужно проверить вручную | [research-framings-080.json:current_project_framings](research-framings-080.json) |
| `P80-CANDIDATE-MEASUREMENT-RECIPE` | Превратить рекомендацию в воспроизводимую проверку её полезности на PostgreSQL | [research-framings-080.json:current_project_framings](research-framings-080.json) |
| `P80-RULE-CATALOG-RELEASE` | Проверять изменение поведения SQL-анализатора при выпуске новых правил | [research-framings-080.json:current_project_framings](research-framings-080.json) |
| `AUTOMATION` | От демонстрации рутины к проверяемой параметризованной процедуре | [research-framings-080.json:broader_framings](research-framings-080.json) |
| `DELEGATION` | Выбор границы делегирования AI для потока однотипных задач | [research-framings-080.json:broader_framings](research-framings-080.json) |
| `HISTORY-CONTRACT` | От пользовательского сценария к допустимым историям распределённого приложения | [research-framings-080.json:broader_framings](research-framings-080.json) |
| `READINESS` | Проверяемый выбор допустимого периода данных для отчёта | [research-framings-080.json:historical_appendix](research-framings-080.json) |
| `DEV82-GRADUAL-LINTER-ADOPTION` | Включить новый линтер в существующем проекте без обязательного разового исправления всего старого кода | [observed-needs-082.json:task_anchors](observed-needs-082.json) |
| `DEV82-DEPENDENT-NATIVE-REBUILD` | Пересобирать зависимый пакет при изменении его локальной build-зависимости, не копируя чужие относительные globs | [observed-needs-082.json:task_anchors](observed-needs-082.json) |
| `SUBSCRIPTION-MAINTENANCE` | Optionally allow non-admins to view and edit subscriptions on questions they can access | [observed-needs-082.json:task_anchors](observed-needs-082.json) |
| `DUPLICATED-ASSET-ORGANIZATION` | When duplicating a dashboard (and the subset of questions inside), create a collection with those questions | [observed-needs-082.json:task_anchors](observed-needs-082.json) |
| `WAIT-FOR-HUMAN` | Feature Request: Support agent.pause() within tool calls | [observed-needs-082.json:task_anchors](observed-needs-082.json) |
| `TRANSFER-LIBRARY` | Make it easier to copy an entire library to another library | [observed-needs-082.json:task_anchors](observed-needs-082.json) |
| `OP83-SQL-ANALYZER-ADOPTION` | Поэтапно внедрить SQL-анализатор в legacy-проект, сохранив явное правило допуска старого долга | [opportunity-comparison-083.json:opportunities](opportunity-comparison-083.json) |
| `OP83-OWNER-BOUND-RECOMPUTATION` | Пересчитывать зависимые результаты через owner-bound ключи и явные связи, а не копировать конфигурационные globs | [opportunity-comparison-083.json:opportunities](opportunity-comparison-083.json) |
| `OP83-STRUCTURED-TRANSFER` | Перенос связанного рабочего набора с явным выбором общей зависимости, независимой копии и замены | [opportunity-comparison-083.json:opportunities](opportunity-comparison-083.json) |
| `OP83-HUMAN-EXTERNAL-WAIT` | Продолжать human-agent workflow после внешнего ожидания | [opportunity-comparison-083.json:opportunities](opportunity-comparison-083.json) |
| `H85-DIAGNOSTIC-CONTINUATION` | Maintain accepted debt across a source transition under an explicit adoptionpolicy. | [mechanical-hypotheses-085.json:hypotheses](mechanical-hypotheses-085.json) |
| `H85-EDIT-TO-IDENTITY` | Edit/fork a computation document while declaring mixed shared and independent computations. | [mechanical-hypotheses-085.json:hypotheses](mechanical-hypotheses-085.json) |
| `H85-CONSTRAINT-AWARE-PREPARATION` | AUTHORED table-preparation task: produce a reusable transformation from a small target example while retaining explicitly declared record identity and multiplicity. Not observed Zotero transfer demand; no permissions, linked-object graph or edit-history semantics. | [mechanical-hypotheses-085.json:hypotheses](mechanical-hypotheses-085.json) |

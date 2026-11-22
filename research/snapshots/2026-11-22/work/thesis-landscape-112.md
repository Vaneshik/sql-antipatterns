# Общая карта исследования — 112

ВКР не выбрана. SQL/DBeaver-анализатор остаётся исходной базой; карта сохраняет и его развитие, и более далёкие постановки. Новые чтения, реальные задачи, авторские наброски и готовые операции — разные слои.

## Что объединено

| Слой | Что в нём находится | Что из этого следует |
| --- | --- | --- |
| Исходные цели |9 вариантов и 10 семейств, сохранены с прежними ID | Новые соседние задачи не подменяют первоначальную цель |
| Прежняя полная карта 105 |17 групп и 138 выбранных provenance-записей | Сохранена точно; дополнительные связи вынесены отдельно |
| Широкие пространства 107–108 |21 пересекающаяся постановка | Поле сравнения, а не 21 новый научный вклад |
| Задачи 109 |7 публичных запросов/рассказов и 2 исследовательских задания | Конкретные действия; не оценка массового спроса |
| Наброски 110 |9 предлагаемых инструментов, корпусов и исследований | Ничего из них не реализовано; повторы/native reuse отмечены |
| Операции 111 |6 известных готовых механизмов | Возможные заимствования; не наши испытания эффективности |

Также сохранены [три чтения 106](broad-gap-tasks-106.md), [четыре комбинации 107](thesis-spaces-107.md) и [пять видов возможного результата 108](evidence/108-contribution-types-root.json). Их нельзя складывать в число новых тем.

## Исходные цели остаются открытыми

| Вариант | Первоначальный результат | Что важно сохранить |
| --- | --- | --- |
| [Диагностика DB-тестов](thesis-options.json) | Выбрать полезную следующую проверку нестабильного integration test | Найти новый дефект и объяснить уже падающий тест — разные задачи |
| [Порядок SQL-review](thesis-options.json) | Обоснованно решить, что делать с советом анализатора | Порядок, повторный review и генерация тестов не одно и то же |
| [Перенос контекста](thesis-options.json) | Перенести аналитическую selection/context между представлениями | Нужны явно заданные scope/единицы/связи |
| [Проверка неоднозначных связей](thesis-options.json) | Выбирать проверку связей по последствиям для аналитического решения | Entity identity, event identity и vector similarity различаются |
| [Приватное воспроизведение](thesis-options.json) | Передать допустимый воспроизводимый материал, сохраняющий нужный симптом | Раскрытие, consistency и пригодность для воспроизведения проверяются отдельно |
| [Исследование результатов](thesis-options.json) | Исследовать разные подгруппы результата | Навигация, доступность и самостоятельное authoring не подменяют этот результат |
| [Адаптация запросов](thesis-options.json) | Перенести определение параметра с локальными исключениями | Намеренное изменение поведения не обязано сохранять старый output |
| [Достаточность частичного результата](thesis-options.json) | Соотнести требование аналитика с контрактом аппроксимации | ANN recall, cost caps и SQL approximation contract не взаимозаменяемы |
| [Готовность входов отчёта](thesis-options.json) | Выбрать допустимый шаг по явной политике готовности | Свежесть, coverage, representativeness и service readiness различаются |

Десять семейств: Сопоставление реальных сущностей; Изменение популяции данных и результата; Историческая идентичность полей при изменении схемы; Атрибуция доступа по audit records; Данные для приватного воспроизведения; Выбор действия при ожидании запроса; Бюджет сканирования облачного запроса; Обучение самостоятельному чтению SQL; Передача цели и допущений SQL коллеге; Поиск назначения, потребителя и владельца legacy SQL. [По-ID сверка](evidence/112-original-reconciliation-sol.json). В частности, назначение/потребитель/ответственный за legacy SQL не установлены навигацией или extraction; ожидание DB-запроса не переименовано в ожидание человека.

## Широкие постановки и их новые связи

| Пространство | Готовый процесс для сравнения | Что добавили 106–111 и чего не установили |
| --- | --- | --- |
| [Диагностика инцидентов и эксплуатационная надёжность](evidence/107-systems-landscape-sol.json) | SRE/runbooks/телеметрия | PARTIAL: восстановление после backup соседнее incident response, не весь процесс расследования. |
| [Распределённые системы: согласованность, сбои и восстановление](evidence/107-systems-landscape-sol.json) | Jepsen + прикладные инварианты | PARTIAL: работа сервиса после переноса не проверка consistency histories. |
| [Производительность и управление вычислительными ресурсами](evidence/107-systems-landscape-sol.json) | Настроенные native autoscalers/policies | DIRECT fleet allocation need, но native capability/gain не установлены; layout/index — иные объекты управления. |
| [Автоматизированное тестирование и поиск программных дефектов](evidence/107-systems-landscape-sol.json) | Coyote/stateful fuzzer + oracle | PARTIAL: regression/matrix не concurrency fuzzing, covering combinations не oracle. |
| [AI-assisted code review / verification](evidence/107-ai-human-landscape-sol.json) | Copilot/агент + CI + reviewer | Review burden grounded; autorepair/testgen не запрошены. Rosette строит по spec, не понимает reviewer intent. |
| [Autonomous agents / research and tool orchestration](evidence/107-ai-human-landscape-sol.json) | LangGraph + предметные tools/checks | Нет нового прямого needs/design/donor покрытия; другие артефакты можно поручить агенту, но это не отдельное обоснование. |
| [Learning / developer understanding](evidence/107-ai-human-landscape-sol.json) | Python Tutor/Parsons/PRIMM + преподаватель | DIRECT task/study grounding; помощь и accepted answer не learning gain. |
| [Collaborative software / knowledge work](evidence/107-ai-human-landscape-sol.json) | JupyterLab RTC + Git/nbdime + review | PARTIAL: research screening и распределение заданий не совместное редактирование произвольного notebook. |
| [Управляемая передача данных и сохранение полезности](evidence/107-data-science-landscape-sol.json) | Anonymizer/synthetic seeds + политика и проверки | Privacy release не получила нового случая или операции. Testing subjects/arrays не дают privacy guarantee. |
| [От поиска подходящих данных к пригодному набору для анализа](evidence/107-data-science-landscape-sol.json) | Thetis/OpenRefine/ETL/PBE + явные mappings | DIRECT join/data preparation; synthesis и retrieval смежны, не равны identity/quality. |
| [Подготовка проверяемого исследовательского вывода](evidence/107-data-science-landscape-sol.json) | ASReview + исследовательский протокол + воспроизведение | DIRECT continued screening task; task judgments не истинность синтеза/полнота evidence. |
| [Самостоятельное создание вычислительных представлений без требования заранее написать программу](evidence/107-data-science-landscape-sol.json) | Umwelt/PBE/доступные таблицы | DIRECT/controlled study grounding; learning не доступность и не полная самостоятельность. |
| [Компиляторы, языковые инструменты и предметные языки](evidence/108-language-storage-sol.json) | MLIR; Rosette sketch/spec как отдельный путь | Конкретная операция completion source; нет нового DSL-user demand episode. |
| [Хранение данных, индексы и физическая организация](evidence/108-language-storage-sol.json) | RocksDB; Rechunker/Faiss для разных физических/retrieval задач | Конкретный rewrite/index output, но public overview не demand evidence и не measured benefit. |
| [Потоковая обработка и инкрементальные вычисления](evidence/108-language-storage-sol.json) | Flink с time/state/recovery | Нет нового прямого случая/операции 109–111; resource/restore смежны, не lateness semantics. |
| [Разбор сетевого взаимодействия и ошибок протокола](evidence/108-network-security-sol.json) | Wireshark + специалист | Нет network need/действия в 109–111. Incident/REST security не подмена протокольного кейса. |
| [Проверка и исправление уязвимостей веб-приложения](evidence/108-network-security-sol.json) | ZAP + ручная проверка/исправление/tests | Только adjacent testing; D109review не security need. Нет нового appsecurity demand/attack/fix chain. |
| [Проверка происхождения сборки и её компонентов](evidence/108-network-security-sol.json) | Attestations + SBOM + проверка политики | PARTIAL: compatibility upgrade не происхождение/подлинность сборки. |
| [От чужого репозитория к первой проверенной рабочей задаче](evidence/108-dev-infra-sol.json) | Dev Containers + repository tasks/CI | DIRECT onboarding fear/task; первая правка не наблюдалась; peer concept learning частичный donor. |
| [Управляемое изменение множества потребителей API](evidence/108-dev-infra-sol.json) | OpenRewrite/semantic patches + review/tests | DIRECT migration, historical stated completion; many-consumer coordination и independent oracle пока нет. |
| [Когда инструмент действительно помогает команде и остаётся в работе](evidence/108-dev-infra-sol.json) | Настроенный анализатор в review + feedback/владелец правил | PARTIAL empirical donors; нет longitudinal team adoption evidence. |

Все связи имеют оговорки о частичном соответствии. [Точная сверка 21 карточки](evidence/112-broad-reconciliation-sol.json) и [машинные crosslinks](thesis-landscape-112.json). Например, миграция совместимости не доказывает происхождение сборки, а работающее приложение после restore не проверяет все consistency histories. Отсутствие нового случая в 109–111 не исключает направление и не отрицает более ранние материалы.

## Что действительно проверялось

Публичные сообщения — слова участников; SQL Puzzles/Umwelt — заданные исследователями задачи; Rosette/ACTS/Rechunker/Faiss/Zooniverse/Peer Instruction — документированные готовые операции. Авторские 9 набросков 110 не являются созданными системами или корпусами. AIDE106 опирается на simulated labels из финальных запросов участников и оценённое время, а не live randomized сравнение.

В ранних файлах 074 есть реальные конечные проверки на PostgreSQL18.6 и stdlib-расчёты на авторских данных. Они не запускали исследуемую extraction pipeline, не наблюдали учащихся и не измеряли пользу человеку. Их результат нельзя переносить на новые идеи или считать свежим end-to-end запуском проекта. [Сверка уровней и точных scope](evidence/112-evidence-reconciliation-sol.json).

Root повторно проверил GitHub: default HEAD совпал с чистой локальной ревизией 7924e9dbd3fd9c8572492f7208144d6aec8e822d, commit от 17 ноября 2026. Сборка, живой DBeaver UI и runtime этим не проверены. [Checkpoint](evidence/112-source-checkpoint-root.json).

## Следующий широкий проход

В новых слоях меньше прямых task accounts для сетей/потоков, security/release acceptance и командного внедрения инструментов. Следующий проход сравнит несколько разных пользовательских исходов в этих областях. Это пробел недавнего покрытия, а не доказанное отсутствие готовых решений. Подробный аудит одного метода, прототип и победитель автоматически не назначаются.

[Очередь](current-question-queue.json), [состояние](state.json), [первоисточники](sources.json), [отчёт 112](reports/112.md). [Индекс происхождения](evidence/112-provenance-index-root.json) сохраняет 138 старых и 57 добавленных выбранных записей:195 указателей, не 195 идей.

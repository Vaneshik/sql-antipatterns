# Публичные задачи и материалы для разных концепций

Прочитаны разные первичные контексты: сообщения разработчиков, пересказ потребности клиента и авторская учебная задача. Они уточняют назначение концепций, но не измеряют нашу пользу.

| Задача | Что подтверждено | Материалы |
| --- | --- | --- |
| [Проверить итог SQL-проекта](https://github.com/dbt-labs/dbt/discussions/10681) | Подменить входы/staging, выполнить несколько преобразований, проверить конечную fact table. | Прочитаны конфигурационные фрагменты и команды; полные business cases/assembler/project не получены. |
| [Анализ SQL локально и в CI](https://github.com/sqlfluff/sqlfluff/issues/1708) | Выбирать dev/test target и переменные для разных этапов анализа. | Нет фактического полного набора profiles/SQL/CI/results; имеются рассказ и reported workarounds. |
| [Загрузка данных после обновления ORM](https://github.com/dotnet/efcore/issues/27939) | Получить пригодную загрузку данных после EF2→6 и сравнить native alternatives. | Author repo README/inventory и reported timing прочитаны; source/setup/independent result oracle/runtime не проверены. |
| [Разнести выпуск схемы и клиентов](https://github.com/prisma/orm/discussions/13922) | Удалить поле, пока ещё может работать старый generated client. | Narrative/schema fragment; полный application/clients/migrations/fixtures не получен. Linked checker только упомянут, не прочитан. |
| [Самостоятельная учебная SQL-задача](https://raw.githubusercontent.com/NUKnightLab/sql-mysteries/master/README.md) | Исследовать SQLite-данные и получить ответ mystery-задачи. | Прочитан README; DB/prompts/solution/отдельные licenses не приобретены/аудированы. |
| [Переиспользуемые метрики во встроенной BI](https://github.com/metabase/metabase/issues/66427) | Дать embedded-BI пользователям самостоятельное создание и применение общей расчётной логики. | Request+docs без прикладной схемы/formula/results/embedding configuration или runtime. |

Что меняется в понимании концепций:

- **Проверить итог SQL-проекта** — Реальная E2E-задача; целый dbt-процесс уже входит в baseline. Это лишь частичное соответствие одиночному RelNode/IDE-изменению.
- **Анализ SQL локально и в CI** — Общее ядро не требует одинакового контекста/вывода. Issue не подтверждает всю задачу debt adoption/release и не доказывает нынешний missing feature.
- **Загрузка данных после обновления ORM** — Поддерживает сравнение data paths, но не спрос на наш генератор и не весь application workload. Тестировать нужно против native split/loading вариантов с экспертом.
- **Разнести выпуск схемы и клиентов** — Native stages/ignore и ручное подтверждение уже описаны. Поддержана broad staged-transition задача, но не необходимость нового конструктора или произвольных compatibility views.
- **Самостоятельная учебная SQL-задача** — Материальный путь к самостоятельной работе, но не готовая задача реконструкции двух запросов и не доказательство learning transfer.
- **Переиспользуемые метрики во встроенной BI** — Current Metabase docs уже описывают native create/use/edit metrics. Вопрос о контексте embedding, не об отсутствии semantic reuse; эффект смыслового сравнения176 остаётся гипотезой.

Публичный материал для более крупных SQL-задач: [Spider2-DBT task metadata](https://github.com/xlang-ai/Spider2/blob/cafb867313aab4e674652054198f383cf4018943/spider2-dbt/examples/spider2-dbt.jsonl). Локально сохранены5 выбранных файлов32 901B при pin `cafb867313aab4e674652054198f383cf4018943`, включая68metadata records. Прочитаны отдельные задания, setup и evaluator. Базы и полные проекты не скачаны, запусков нет. Это потенциальный источник задач для проектного SQL/аналитики, не готовый материал всех шести концепций. [Manifest](corpus/177/spider2-dbt/manifest.json), [объём чтения и ограничения](evidence/177-spider-material-root.json).

Границы:

- Шесть контекстов разной природы:4 firsthand reports,1 customer relay и1 авторская учебная задача. Это не6 независимых исследований пользы и не оценка распространённости.
- Публичные источники поддерживают разные части концепций. Ни один отдельный issue не подтверждает всю предлагаемую систему или её пользу; closing/answered не равно code fix.
- Новые scope corrections: общее ядро IDE/CI допускает разные targets/inputs; reusable metrics уже целый native core Metabase; учебная mystery не observed learner-transfer failure. Концепции176 сохранены неизменными, уточнения добавлены здесь.
- Spider2-DBT: фактически сохранены5 pinned файлов32 901B с SHA256/Gitblob; JSONL содержит68metadata records. README говорит69, site/table68. Проектные деревья и DB start/gold archives не получены; это не68готовых к запуску проектов.
- Root прочитал selected setup/evaluator статически. Счёт по intersection submitted/gold IDs требует явного учёта coverage при будущей оценке. eval_utils/gold correctness не аудитировались; результаты не получены.
- Авторские controlled tasks с независимыми expectations допустимы. Реальный запрос не обязательный вход для инженерной/корпусной ВКР; человеческая польза требует соответствующих реальных данных.
- Другие направления174, сценарии175, концепции176 и полная карта173 сохранены. Новых предметных запусков, участников, установок, контактов или изменений основного проекта нет.

[JSON: контексты и полные исходные карточки](public-tasks-and-materials-177.json). Исходные чтения: [developer](evidence/177-developer-contexts-sol.json), [workload/change](evidence/177-workload-change-contexts-sol.json), [learning/analysis](evidence/177-learning-analysis-contexts-sol.json). [Концепции176](sql-concepts-176.md), [другие темы174](wide-task-comparison-174.md), [полная карта173](thesis-landscape-173.md).

Следующий шаг: Широкая ротация178: вернуться к другим сохранённым целям за пределами последних шести SQL-концепций. Три Sol по2разных finished jobs: контекст передачи/понимание legacy purpose; готовность входных данных/межсистемная identity; безопасное воспроизведение/передача исследовательского результата. Сначала сравнить полезные артефакты и полные готовые процессы, потом условные заимствования. Не объявлять эти известные семьи новыми, не закрывать их смежными SQL-источниками, не продолжать ближайший ORM/Metabase issue. Максимум2primaryURLs наагента, без prototype/микрофикстур/выбора темы.

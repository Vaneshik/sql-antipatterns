# Реальные артефакты трёх методов

| Метод | Что действительно прочитано | Что не установлено |
|---|---|---|
| OREO | Pinned author README, parameter JSON, dependencies и Spark-replay entrypoint | Полный dataset/schedules, current build, независимые ответы и живое concurrent switching |
| Falcon | Pinned README, один config-класс, root Apache2.0 | Конкретный заполненный migration command/keyset, expected output и рабочая установка |
| TorXakis | Pinned README, Queue.txs с sockets/codecs, root BSD3 | Современная сборка/solver/SUT, adapter к WebSocket и нормальный FIFO-test closure выбранного примера |

Ревизии: OREO c1150d01882d4eb3c412b4fb214f553517af6c73; Falcon a193001e1e087ac26c560544420d19871e824b4d; TorXakis fe920cd46300369060e0b05b1071977290ae3e90. Это закреплённые исходники, а не автоматически ревизии опубликованных экспериментов. TorXakis pin датирован2025, paper2019.

## Что изменилось в понимании готовности

OREO имеет физический replay-путь, а не одну симуляцию алгоритма. Прочитанный entrypoint сначала выполняет перестройки, затем проигрывает выборку запросов и масштабирует средние времена. Начальная подготовка и повторное использование каталогов требуют отдельного учёта. Этот путь не подтверждает live background swap под concurrent workload.

Falcon README описывает Java11/Maven/Docker/Artemis/Pathstore и распределённый setup. Прочитанный config-класс задаёт транспортные поля и planID, но не является заполненным примером миграции. Неизученные client classes могут содержать нужный интерфейс; его отсутствие не утверждается.

В Queue.txs TorXakis literal overflow возвращает True, а enqueue требует его отрицания. Это статически отключает добавление в выбранном файле. Источник сохранён без исправлений; намерение автора и runtime не выяснялись. На этом нельзя основывать вывод о дефекте движка или новую тему ВКР. README содержит исторические package/build examples; текущая совместимость неизвестна.

[Полные карточки и immutable URLs](ready-artifacts-133.json), [сверка готовности](evidence/133-artifact-review-root.json), [независимое чтение root](evidence/133-artifact-reading-root.json). Root отдельно прочитал три README, OREO replay и TorXakis model. Лицензии прочитаны назначенными агентами только в указанных root scopes; dependency audit не проводился. Для OREO license grant не установлен в этом чтении.

Ни один stack не устанавливался и не исполнялся. Не было dataset/benchmark/solver/SUT runs, миграций или сетевого трафика. Появление metrics file либо имя примера не являются независимым oracle.

[Методы132](primary-operations-132.md), [задачи131](task-led-breadth-131.md), [полная карта130](thesis-landscape-130.md) сохранены. Следующий проход — разные варианты применения/вклада с учётом этих реальных интерфейсов и независимых задач. Готовое reuse, engineering/empirical и честный nontransfer допустимы; прототип и победитель не выбраны.

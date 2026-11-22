# Возврат к шести менее обновлённым задачам

Исходные цели и полные готовые альтернативы скопированы точно. Предлагаемые операции не заменяют цель более простым proxy.

| Работа | Готовая основа | Возможный законченный результат |
| --- | --- | --- |
| Риск аналитического решения | Roomba / QDA | Review links по влиянию на конечное действие, с явным loss и ограничениями вероятностей. |
| Сущности и события | Splink production lookup | Выпустить lookup и пригодный event→entity анализ без потери независимо определённых событий. |
| Получение пригодных данных | TLC + OpenRefine / ETL | Получить официальный набор и подготовить принимаемый day×zone продукт. |
| Первая самостоятельная задача | CodeTour + pytest contributing | Новичок создаёт проверенный regression-test patch по новому отчету после снятия тура. |
| Бюджет сканирования | BigQuery native controls | Завершить полезный точный запрос в заданных scan allowance и location. |
| Допуск обработки по периоду | Airflow 2.10.5 | Permit/wait и полезная обработка по independentlysupplied policy/period/manifests. |

## Что осталось неизвестным

Для decision-risk нужны внешний итоговый decision/loss и соответствия, а не один confidence matcher. Для сущностей — независимые correspondences и события, для подготовки данных — реальные файлы и потребительские требования, для onboarding — подходящий report/fix и самостоятельная работа человека. Эти материалы ещё не получены в211.

BigQuery dry run и maximumBytesBilled дают готовые controls, но полезный запрос здесь не выполнялся и billing-проект не использовался. Configured Airflow может реализовать period/manifest gate: [статический пример](evidence/211-static-boundaries-root.json) показывает лишь, почему два обновлённых dataset не означают разрешение одного периода. Это не найденный runtime-баг.

Дальше — три разных materialpackages: correspondence data с метками, официальные tripdata с lookup/словарём, и issue/source/fix пакет для чужого репозитория. Получение bytes и метаданных не будет называться matching, ETL, обучением или измеренной пользой.

[Полные карточки](less-updated-whole-jobs-211.json), [разбор](evidence/211-review-root.json), [чтение root](evidence/211-source-check-root.json), [общая карта](thesis-landscape-210.md).

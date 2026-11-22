# Общая карта ВКР: направления и реальные доказательства

Тема не выбрана. Сохранены19исходных целей,21макрообласть,17групп чтения и все прежние направления. Последние задачи хранения, потоков и требований дополняют карту; SQL-проект остаётся одной из возможных площадок.

## Что добавили146–149

| Область | Разные действия | Текущая готовность |
|---|---|---|
| Хранение и поиск | Exact numeric encoding; filtered ANN; пригодная Parquet-выгрузка; distributed sparse result | Методы/контексты прочитаны. Native dataset/consumer путь выполнен на8авторских строках; ANN/replica correctness не исполнялись |
| Потоки и потребители | IVM; temporal episodes; typed change delivery; final sessions; читаемая копия | Методы и native alternatives прочитаны. CDCsource/config закреплены, но Serverimage не загрузился и nativeопыт не стартовал |
| Требования и межсервисные изменения | Example discovery; goal/obstacle revision; fresh needs; external obligations | Четыре авторских задачи с отдельными условиями/рубрикой; feasibilityunknowns сохранены, исследования с людьми нет |

[Шесть методов146](primary-method-breadth-146.md), [шесть контекстов147](task-led-breadth-147.md), [три постановки148](cross-domain-possibilities-148.md), [практические материалы149](ready-materials-149.md). Это18разнотипных записей, а не18новых изобретений.

## Как читать практические результаты

Dataset-проверка действительно прошла snapshot→Parquet→Arrow/DuckDB. Ошибки ожидаемых count и их исправления сохранены, включая одно post-output исправление. Root независимо пересчитал ответы и прочитал файлы. Это finite correctness/feasibility, не слепой held-out результат, comparison study или user benefit.

CDC-материалы содержат реальные закреплённые README/config/license и driver с пятью ожидаемыми фазами. SQLite-проверка подтверждает лишь согласованность этих ожиданий. Две terminal сетевые ошибки загрузки Serverimage не являются ни несовместимостью метода, ни успешным native запуском. Эта задача остаётся конкретным следующим действием.

В требованиях нельзя обещать remote-receipt deadline при неизвестной длительности outage. Корпус теперь требует выяснить осуществимость или пересмотреть scope; допустимые варианты условные, один нормативный приоритет намеренно неизвестен. Проверка конструкции не заменяет результаты участников.

## Сохранённая широта

[Предыдущая общая карта145](thesis-landscape-145.md) сохраняет языки/security, исследовательские workflows, связывание данных, сети, невизуальное авторство, review/release, observability и subject access; более ранние recovery/performance/education paths также остаются в JSON150. Последние три ветви не образуют shortlist.

[19исходных целей](evidence/150-original-reconciliation-sol.json) и [21макрообласть](evidence/150-macro-reconciliation-sol.json) сохраняют каждое историческое значение. Новая schema/bag equality не доказывает смысл данных, приватность, learning transfer, DBwait, budget или purpose старого SQL. Полный готовый процесс с одинаково информированным экспертом может быть достаточным; инженерный artifact, корпус, эмпирика и честный reuse остаются допустимыми результатами.

## Проверка сохранности

[Индекс](evidence/150-provenance-index-root.json):326прежних координат сохранены точно, добавлено18, итого344ссылки на записи — не344идеи. [Реестр доказательств](evidence/150-evidence-reconciliation-sol.json) различает source studies, design, actual runtime и пользу.

[Source checkpoint](evidence/150-source-checkpoint-root.json): GitHub/localHEAD7924e9dbd3fd9c8572492f7208144d6aec8e822d совпадают, checkout чистый. [MARTEarchive](evidence/150-material-retention-root.json) реально сохранён и rehashed150; [149материалы](evidence/150-current-material-retention-root.json) перепроверены:31dataset/30delivery/4corpusfiles. Rehash не новыйdomainrun.

[Полная JSONкарта](thesis-landscape-150.json), [root-сверка](evidence/150-retention-review-root.json), [интеграция](evidence/150-integration-check-root.json). Далее: продолжение CDCclosure одной ветвью и новые методы concurrency/debugging и совместной интерпретации двумя другими. Основной проект не изменён; фонового исследовательского сервиса нет.

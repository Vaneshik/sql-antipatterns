# Новые первичные исследовательские входы — 115

Прочитаны ограниченные method/example/evaluation sections шести работ 2024–2025 из разных областей. Поиск сменил материал после повторов 114. Даты относятся к работам, а не к сегодняшнему чтению. Это известные опубликованные методы, не наши новые алгоритмы.

| Работа/операция | Публикация | Конкретный выход | Существенная граница |
| --- | --- | --- | --- |
| [CutTool / graph cuts](https://hpi.uni-potsdam.de/hirschfeld/publications/media/BlumscheinNiephausStancyWimmerLinckeHirschfeld_2024_FindingCutsInStaticAnalysisGraphsToDebloatSoftware_AcmDL.pdf) | 2024, ISSTA | Выбранные cuts -> уменьшенная специализированная сборка | Меняется допустимый usage; нельзя считать все непокрытые функции ненужными |
| [SAM / semantic conflicts](https://research.chalmers.se/publication/541567/file/541567_Fulltext.pdf) | 2024, JSS | Тесты разных revisions -> runnable witness взаимодействия веток | Interference не доказывает конфликт намерений и не исправляет merge |
| [SIEVE / eviction](https://www.cs.cmu.edu/~rvinayak/papers/sieve-nsdi24-simpler-than-lru.pdf) | 2024, NSDI | Поток обращений -> выбор вытеснения объекта из кеша | Retention policy не validity/invalidation; нет одного победителя на всех source datasets |
| [AnyBlox / self-decoding data](https://www.cs.cit.tum.de/fileadmin/w00cfj/dis/papers/anyblox.pdf) | 2025, PVLDB | Encoded data+decoder -> batches в принимающем host | Переносимость/изоляция не semantic correctness; cold/warm cost раздельно |
| [DynaVis / command to control](https://arxiv.org/html/2401.10880) | 2024, CHI | Запрос редактирования -> edit и persistent widget | У study был NL+staticcontrols baseline; эффект всего treatment не только widget |
| [DialogLab / interaction rehearsal](https://erzhenh.com/pdfs/uist25_DialogLab.pdf) | 2025, UIST | Сценарий+контролируемое отклонение -> пересмотренный interaction design | Симуляция не реальные участники и не formal verification |

## Чем они меняют набор возможных действий

Теперь в карте есть операции изменения поддерживаемой функциональности программы, обнаружения взаимодействия revisions, управления содержимым кеша, переноса decoder вместе с данными, порождения повторно используемого управления и репетиции interaction design. Это разные результаты; их не нужно сводить к общему предупреждению или журналу решений.

[Root-сверка отличий](evidence/115-operation-delta-root.json) показывает связь с прежними идеями. Например, self-decoding bundle не равен новой chunk layout, а тест поведения merge не равен однозначному знанию намерения автора. Повторное использование каждой готовой операции остаётся полноценной альтернативой.

## Что действительно прочитано и проверено

[Programming/evolution](evidence/115-program-research-sol.json), [data/systems](evidence/115-data-systems-research-sol.json), [human interaction](evidence/115-human-interaction-research-sol.json) содержат фактические разделы, примеры, даты, готовые процессы и negative/native-sufficient случаи. У SAM evaluationscope — только abstract; полного empirical section не прочитано. Репозитории и runtime не проверялись. Недоступный sMerge не используется как источник фактов.

Root независимо прочитал выбранные §3–3.3 AnyBlox: decoder может быть в файле либо связан metadata, host получает Arrow batches; проверки authority/meaning из этого не следуют. [Scope независимого чтения](evidence/115-anyblox-root.json).

Source studies с 24 участниками DynaVis и 14 DialogLab — не наши измерения. DynaVis не сравнивался с одним лишь чистым чатботом; DialogLab не устанавливает реальность поведения всех personas. Benchmarks SIEVE/AnyBlox имеют свои workloads и исключения затрат. Ничего из этого не обещает выигрыш нашему проекту.

Дальше — несколько действительно изменённых transfer hypotheses из этих операций и полной [карты112](thesis-landscape-112.md). Для возврата к старой идее потребуется показать конкретную разницу во входе, действии, выходе или предпосылке. Отсутствие применимого переноса тоже фиксируется; новой необходимости в инструменте и прототипа автоматически не возникает.

[Машинный срез](recent-research-115.json), [отчёт](reports/115.md), [очередь](current-question-queue.json).

# Возможные вклады ВКР — 100

Актуальный пересмотр: [проверка полных методов101](whole-method-challenge-101.md) нашла сильные предшественники для всех шести основных операций. Ниже сохранена авторская постановка100; алгоритмическая новизна не установлена.

Шесть контрастных иллюстраций из полной карты: обучение, данные, совместный research, authoring, сопровождение кода и права доступа. Это не shortlist и не шесть новых алгоритмов. Все примеры авторские и не исполнены; пользы человеку мы не измеряли.

| Результат для человека | Что он делает / получает | Что изменено в постановке | Связь с проектом |
| --- | --- | --- | --- |
| Читать новый SQL без подсказки | Ученик прогнозирует обязательные и зависящие от данных последствия данного edit, строит change-impact map; затем читает иной запрос без карты. | Меняется объект учебного ответа: не собрать правильный SQL, а выразить edit→observable-result relation. | Близко к SQL-проекту; нужны task/feedback/assessment modules. |
| Связывать сущности, сохраняя отдельные события | Автор строит occurrence→entity mapping и отдельные entity/event views; event dedup задаётся отдельным контрактом. | Меняется исполняемая data model и единицы output, а не review queue, comparison cohort или annotation batch. | Смежное data-quality authoring или standalone. |
| Продолжить чужой research проверкой альтернативы | Получатель формулирует различающий вопрос, проверяет материалы и пишет самостоятельный сравнительный ответ в отдельной ветке. | Меняется поручение и содержательный результат, а не только пакет history/links098. Generic fork/critique уже известны. | Существенный research/HCI reframe. |
| Изменить порядок вычислений и продолжить кодом | Автор перемещает поддержанный шаг, меняет inputs и получает новую runnable program version; execution/results только при будущем запуске. | Редактируются существующие шаги и связи; не просто append GUI action098. Порядок намеренно меняет смысл. | Существенный computation-authoring reframe. |
| Завершить миграцию связанных участков кода | Scoped recipe меняет setup/use/cleanup целиком либо оставляет неподдержанные contexts для ручной миграции. | 099adapter в основном сохраняется; context-sensitive semantic patching известен. Это честный engineering вариант, не новый метод. | Существенный developer-maintenance reframe. |
| Проверить точное намеренное изменение прав | Owner задаёт точные delta relations либо target relation; проверка находит unexpected и missing intended changes в обе стороны. | От нескольких regression scenarios099 переход к явно заданной relation изменения. Set difference/verification — известные операции. | Существенный policy-tooling reframe; не PostgreSQL GRANT/RLS. |

## Как отличить вклад от обёртки

**L100-READING-CHANGE-IMPACT**. Teacher active questions+SQL trace+те же contrasts и practice time. Карта может не давать лучшего переноса. Independent new-query reading, не training/writing score; участников и измеренного gain нет. [Подробная гипотеза](evidence/100-learning-data-contributions-sol.json).

**D100-UNIT-PRESERVING-ENTITY-RECIPE**. Native linkage+mapping tables+SQL/ETL+те же unit contracts/tests могут полностью закрыть задачу. Event loss/duplication и entity correctness по заранее заданным units; имя/score/count не oracle. [Подробная гипотеза](evidence/100-learning-data-contributions-sol.json).

**C100-CONTRASTIVE-RESEARCH-CONTINUATION**. CoSense-style workspace+обычный документ+то же явно сформулированное поручение могут быть достаточны. Обоснованность ответа; включить задачи, где исходная позиция верна. Не считать число возражений успехом. [Подробная гипотеза](evidence/100-collaboration-authoring-contributions-sol.json).

**C100-REORDER-COMPUTATION**. Native graph/pipeline editor или notebook reorder+refactoring с теми же constraints/runtime может быть достаточно. Oracle — intended edited computation, не обязательное равенство старого и нового outputs. [Подробная гипотеза](evidence/100-collaboration-authoring-contributions-sol.json).

**M100-CONSUMER-REWRITE**. Native Coccinelle/appropriate codemod+эксперт с тем же contract уже может создать тот же patch. Expected behavior/consumer edits независимо заданы; apply/compile/testpass — отдельные проверки. [Подробная гипотеза](evidence/100-migration-policy-contributions-sol.json).

**P100-DESIRED-DELTA-CHECK**. Native policy symbolic queries/tests с тем же desired contract; для preservation native Equivalent уже достаточно. Scope/model/intent заданы независимо. Частичные требования не превращаются в полное equality. [Подробная гипотеза](evidence/100-migration-policy-contributions-sol.json).

Известные механизмы: SQL tutor/active tasks, linkage и relational views, CoSense/workspaces, mage/Node-RED/notebook editing, Coccinelle, Cedar symbolic comparison. Набор компонентов не становится новым методом автоматически. Возможен полезный engineering adapter или независимый эмпирический результат, включая отрицательный. Сравнение включает экспертную работу native средствами и полный труд подготовки/поддержки.

## Исправления root-review

- Желаемые разрешения и точный прирост доступа — разные входы. Для exact delta нужны корректные область и нормализация; partial must-allow/must-deny — только частичные обязательства, а не полный target.
- При перестановке вычислений равенство старого и нового результата может быть ошибочным oracle: пользователь намеренно меняет программу.
- Entity mapping сохраняет events только при корректном контракте единиц и multiplicity. Слияние всех альтернативных mapping в один join может размножить события. Conservation tests не доказывают истинную identity.
- Контрастивное research-поручение не должно поощрять опровержение ради опровержения: в оценке нужны случаи с правильным исходным выводом.

[Полный разбор root](evidence/100-root-structural-review.json). Новых первоисточников, runtime, прототипов и участников в этом цикле нет. Controlled author tasks допустимы при независимых requirements/oracle; отсутствие production dataset не автоматическое опровержение.

Проверка101 пересмотрела методические claims в пользу ready reuse, предметной инженерии или независимой эмпирической оценки. Узкий unsupported case не используется для спасения новизны. [Общая карта097](thesis-landscape-097.md) остаётся открытой целиком. [Предыдущие формулировки090](thesis-contributions-090.md) и [их challenge091](ready-workflows-091.md) сохранены.

# Шесть разных концепций вклада

Наброски задают конкретную операцию и пригодный результат. Новизна и польза не доказаны; готовые полные процессы остаются сильной альтернативой. [Полные карточки](broad-generative-concepts-192.json).

| Работа | Что предлагается изменить | Конечный артефакт |
| --- | --- | --- | --- |
| Диагностика падающего DB-теста | Выбор пригодного контраста: version, order или reset | Воспроизводимая пара контекстов и полезная следующая проверка. |
| Review связей по риску решения | Совместные matching-сценарии и review групп связей | Назначение выполнимой проверки, различающей конечные decision outcomes. |
| Обоснованный SQL-review | Собственное решение, затем проверка decision-changing основания | Пригодное решение оставить, изменить или запросить конкретный факт. |
| Доступное создание и перестройка структуры | Правки связанной группы через выбранные отношения | Сохранённый editable artifact с нужными directed relations и возможностью следующего изменения. |
| Перенос аналитического контекста | Selection становится пригодной cohort relation для target | Целевой SQL/view или native configuration на правильном population/grain. |
| Импорт определения параметра | Одно target изменение с сохранёнными локальными исключениями | Пригодное target definition и используемый параметр одной question. |

## Диагностика падающего DB-теста

Граница: git bisect/iDFlakies/CANNIER уже умеют поиск и order testing; новое отличие — условный выбор пространства проверки, а не новый bisect.

[Заимствуемый механизм, конкретные шаги, контрпример, whole baseline и затраты](evidence/192-triage-linkrisk-concepts-sol.json).

## Review связей по риску решения

Граница: Sobol предполагает независимые inputs; constrained links не получают готовые risk estimates. Roomba/QDA+эксперт вправе выбирать группы.

[Заимствуемый механизм, конкретные шаги, контрпример, whole baseline и затраты](evidence/192-triage-linkrisk-concepts-sol.json).

## Обоснованный SQL-review

Граница: Human-first/update уже известны. Число пересмотров или согласие с advice не correctness и не learning transfer.

[Заимствуемый механизм, конкретные шаги, контрпример, whole baseline и затраты](evidence/192-review-accessible-authoring-concepts-sol.json).

## Доступное создание и перестройка структуры

Граница: A11yBoard уже create/connect/edit; native macros/groups доступны comparator. Удобство и самостоятельность без людей не установлены.

[Заимствуемый механизм, конкретные шаги, контрпример, whole baseline и затраты](evidence/192-review-accessible-authoring-concepts-sol.json).

## Перенос аналитического контекста

Граница: Snapshot membership и reevaluated predicate различны; ParaView linking одного dataset не даёт cross-source mapping.

[Заимствуемый механизм, конкретные шаги, контрпример, whole baseline и затраты](evidence/192-scope-adaptation-concepts-sol.json).

## Импорт определения параметра

Граница: RFC copy работает внутри target document. Equality test не business meaning, arbitrary interpreter не получает HTTP atomicity автоматически.

[Заимствуемый механизм, конкретные шаги, контрпример, whole baseline и затраты](evidence/192-scope-adaptation-concepts-sol.json).

Ни одна концепция не выбрана победителем. Это пять менее обновлённых исходных целей и доступное создание структур; остальные направления сохранены в [общей карте](thesis-landscape-191.md). Новых программ, запусков и человеческих испытаний в 192 не было. [Разбор root](evidence/192-review-root.json), [проверка границ первичных механизмов](evidence/192-source-check-root.json).

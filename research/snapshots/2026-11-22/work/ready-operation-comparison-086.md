# Гипотезы085 после сравнения с готовыми операциями

В трёх разных областях проверены ближайшие методы/механизмы. Главный вывод: **собственные matching, graph-extraction и constrained-search алгоритмы сейчас не обоснованы**. Заимствование и адаптация остаются возможными результатами ВКР; их пользу ещё не измеряли.

| Гипотеза | Что уже реализовано | Обновлённая заявка |
| --- | --- | --- |
| Перенос diagnostic debt | StaticTracker: refactoring-adjusted metadata, матрица кандидатов, глобальное Hungarian matching. Capacity/дополнительные ограничения — обычные assignment operations | Reuse tracker + explicit adoption policy. Не новый diagnostic-assignment алгоритм |
| Edit→identity вычислительного документа | Node-RED: extraction selection→subflow, анализ границ, новые container/instance IDs, rewiring, history | Reuse structured editing; связь с named incremental runtime пока engineering adapter без установленного преимущества |
| Requirements-aware preparation | Morpheus: typed components, приближённые specs, SMT deduction, sketch completion и partial evaluation | Reuse constrained synthesis с возможной доменной grammar/spec адаптацией; не новый pruning method |

## Различия, которые нельзя потерять

**StaticTracker** исследует tracking warnings между ревизиями, а не разрешение сохранять исключения. Его global assignment — сильнее простого ASTdiff/firstmatch baseline. Readscope не подтверждает готовый all-optimal waiver UI или SQL support. Но ordinary constraint tools и известная070stability уже покрывают соответствующие общие операции085 — поэтому не выделяем ещё меньшую «новую» фичу про ties.

**Node-RED** показывает, что extraction/rewiring/history — конкретные готовые операции, а не только абстрактный граф. Общий template при этом не означает один общий execution instance или cache entry. Native subflow semantics и pure named-computation semantics различаются. Неустановленная поддержка mixed fork или cache adapter не является доказанным пробелом.

**Morpheus** непосредственно занимает component/specification-guided candidate filtering. UNSAT для текущего sketch не запрещает все более глубокие refinements. Effect summaries должны иметь заявленную область корректности; finite example не доказывает намерение для всех inputs. Ограниченный readscope по identity-lineage/activeexamples не используется для спасения гипотезы более узкой заявкой.

## Что проверил root

Root прочитал все три карточки и независимо проверил selected Node-RED source по tag4.0.9. Raw physical function находится на640–908, включая moveNodeToTab867 и history902. Первоначально записанный диапазон597–846 был неточен для этой нумерации; root дочитал функцию и явно сохранил исправление. Callee/deploy/runtime не исследовались — end-to-end node identity из этого не следует.

Методы/инструменты не запускались, артефакты не устанавливались. Это проверка capabilities и научных механизмов, не эксперимент эффективности.

## Возврат к широкой карте

Следующий шаг — обновить общий landscape, включая прежние семьи и реальные задачи082–083, а не объявлять последние три гипотезы новым обязательным shortlist. Разделить ready reuse, возможный engineering/empirical вклад и неразрешённый исследовательский вопрос. Победитель и смена темы не выбраны; автоматических fixtures/prototype/userstudy нет.

Карточки: [StaticTracker](evidence/086-diagnostic-ready-comparison.json), [Node-RED](evidence/086-document-ready-comparison.json), [Morpheus](evidence/086-synthesis-ready-comparison.json). [Root source check](evidence/086-editor-check-root.json), [JSON-синтез](ready-operation-comparison-086.json), [исходные гипотезы085](mechanical-hypotheses-085.md).

# Три механизма-кандидата068

Это проверяемые гипотезы и варианты заимствования. Новизна и польза не установлены; победитель не выбран.

| Идея | Что меняется в действии | Готовая опора | Что осталось проверить |
|---|---|---|---|
| [Ученик учит исполняемую модель чтения SQL](evidence/068-interaction-mechanism.json) | learner recipe → faithful consequences → independent feedback → recipe revision | Betty learning-by-teaching; native step viewer and self-explanation comparison | SQL student-model fidelity and unaided new-query transfer; no result observed |
| [Последовательно уменьшать воспроизведение, сохраняя выбранный сбой](evidence/068-evidence-selection-mechanism.json) | subset/complement proposal → isolated replay outcome → retain smaller same-failure case or refine | ddmin and SQLreduce; known045 reproduction task | Closed stable repro and cost including setup/dependency annotation; no execution |
| [Ответвить анализ и повторить выбранные последующие шаги](evidence/068-branch-reuse-mechanism.json) | checkpoint → changed operation → replay selected suffix → retain A/B recipes and compare outputs | OpenRefine operation JSON, Trrack/Git/notebook branches and existing run/diff | Actual alternate-analysis task and equal-info workflow cost; no outputs executed |

[Сводка и ограничения](reports/068.md). Не путать результаты donor study с нашим SQL-экспериментом.

Обновление069: [ближайшие существующие решения](mechanism-comparison-069.md). Общие tutoring/reduction/branching заняты; узкие interaction/harness hypotheses и availability разделены.

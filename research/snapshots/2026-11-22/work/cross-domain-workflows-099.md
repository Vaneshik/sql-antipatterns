# Другие задачи и готовые процессы — 099

Ротация за пределы notebook/HCI: безопасность, сопровождение кода, воспроизводимость. Три процесса уже имеют сильные готовые механизмы. Ни один не назначен темой ВКР; доработки ниже — авторские гипотезы, которые могут оказаться ненужными.

| Завершённая задача | Готовый процесс | Возможное действие и артефакт | Когда достаточно готового |
| --- | --- | --- | --- |
| Изменить права, сохранив нужные разрешения и запреты | [Cedar Analysis: old/new policies+schema→semantic relation→редактирование→повтор compare; authorizer/tests отдельно.](https://aws.amazon.com/blogs/opensource/introducing-cedar-analysis-open-source-tools-for-verifying-authorization-policies/) | Из independently declared must-allow/must-deny scenarios сформировать исполняемые запросы/assertions и команду native compare. Authorization regression pack с привязкой policy/schema/context и отдельно ожидаемой relation. | Preservation refactor в поддержанном scope уже проверяется native compare; готовые tests покрывают intentional delta. |
| Обновить код потребителей после изменения API | [Coccinelle semantic patch→scoped source edits→review/manual exceptions→compile/tests.](https://coccinelle.gitlabpages.inria.fr/website/rules/) | Доменный migration recipe задаёт допустимые контексты; готовый engine меняет поддержанные sites, остальные оставляет для ручного переноса. Реальный source diff, reusable rule и явно нетронутые места; не только compatibility warning. | Поддержанные deprecated spin-lock initialization patterns уже преобразуются готовым правилом; адаптер не нужен. |
| Получить из чужого артефакта конкретный проверяемый результат | [ReproZip: trace/dependency bundle/workflow→inspect runs/I/O/provenance→compatible unpack/run→retrieve/compare outputs.](https://www.usenix.org/system/files/conference/tapp13/tapp13-final16.pdf) | Связать declared claim с named run/output/reference relation; изменённые inputs отделить как exploration. Scoped result для конкретного comparison: pass/mismatch/not-executed; отдельный exploration result. | Bundle уже содержит named run, expected output/check script и инструкции — native workflow достаточен. |

## Границы и связь с ВКР

- **J99-AUTHORIZATION-CHANGE**: Equivalent не исправляет старую политику; More/Less Permissive не good/bad без требований. Полнота анализируемого фрагмента и текущая совместимость CLI не проверены. Security-tooling reframe; Cedar не PostgreSQL GRANT/RLS. [Точный scope чтения](evidence/099-policy-change-sol.json).
- **J99-CONSUMER-MIGRATION**: Применение патча не доказывает intended behavior; compile/test проверяют свои условия. Документация не empirical migration-success study. Repository/language migration reframe; C SmPL не arbitrary SQL/dialect migration. [Точный scope чтения](evidence/099-interface-migration-sol.json).
- **J99-RESEARCH-RESULT-USE**: Происхождение не воспроизводимость, совпадение вывода не истинность научного утверждения. Захват зависимостей одного run не закрывает все branches. Scientific reproducibility reframe; SQL лишь один возможный шаг. [Точный scope чтения](evidence/099-artifact-use-sol.json).

Cedar Analysis прочитан как developer walkthrough2025 и reference CLI; формальные proofs, solver и применимость ко всем constructs не аудированы. Coccinelle — official docs и конкретное 21-строчное правило; успешную миграцию мы не запускали. ReproZip — метод2013 и текущая документация2.0; архитектуру старой статьи не выдаём за текущую. Документированная возможность не означает проверенную установку.

Root отдельно проверил [schema-validation boundary](evidence/099-validation-boundary-root.json) и [Coccinelle edits/modes/review](evidence/099-coccinelle-root-check.json). При сравнении native baseline получает те же требования, исходники, schema/data и reference checks, а его автор может создать те же tests/recipes. Считаем полный труд подготовки, ручных исключений и проверки.

## Возможные вклады

Во всех трёх случаях пока уместна инженерная адаптация или эмпирическое сравнение. Конечные author-designed задачи допустимы с независимо заданными требованиями и oracle; естественные случаи полезны для переносимости, но не обязательный входной барьер. Применившийся patch, выполненный test и совпавший output — разные проверки, ни одна не доказывает автоматически полезность человеку.

Сочетание готовых механизмов тоже не гарантирует новизну. Следующий проход соберёт контрастные формулировки из **всей** карты: обучение, смысл данных, совместный research, authoring, migration и policy checking. Для каждой нужен конкретный новый результат и случай, где native workflow делает доработку лишней. Это иллюстрации возможного вклада, а не shortlist.

[Общая карта097](thesis-landscape-097.md) · [предыдущие разные процессы098](broad-workflows-098.md) · [актуальная очередь](current-question-queue.json).

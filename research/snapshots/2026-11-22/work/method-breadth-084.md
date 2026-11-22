# Три разных метода для дальнейшего изобретения084

Три Sol-агента прочитали конкретные алгоритмические разделы, входы/выходы и оценку трёх работ. Это методическая ширина, а не три готовые новые функции. Работы разного возраста: зрелый исторический метод может быть полезнее формально свежего названия.

| Метод | Что делает | Возможный перенос и необходимая граница |
| --- | --- | --- |
| **RefactoringMiner3.0 AST differencing** | Строит correspondence с контекстом и refactoring evidence; допускает one-to-many/many-to-one | Сопоставлять old/new diagnostics при adoption. Соответствие AST не доказывает прежний смысл warning и не разрешает автоматически переносить exception |
| **Nominal Adapton** | Explicit names/namespaces задают, какие вычисления переиспользуются между изменёнными запусками; demand запускает нужное обновление | Версионируемый вычислительный документ со стабильными шагами. Не даёт автоматически identity или корректность внешних DB effects |
| **Foofah** | По input/output таблицам ищет программу из разрешённых преобразований; A*-inspired search и pruning | Получать читаемый preparation recipe из желаемой формы. Identity/reference/permission transfer связанной библиотеки требует другой семантики и операторов |

## Что принципиально различается

Первый метод **выводит предполагаемое соответствие** между версиями. Второй **принимает явно заданную идентичность** вычислений. Третий **принимает пример цели** и ищет согласующуюся программу. Ни одна из этих операций не заменяет другую и не подтверждает намерение пользователя автоматически.

Это даёт несколько разных путей развития: policy-aware diagnostic correspondence; editing-aware incremental document; constrained example-guided preparation. Они пока авторские гипотезы адаптации. Сначала сравнивать с готовым matcher/incremental engine/PBE, а не только с ручным полным пересчётом или одним промптом. Для переноса Java AST в SQL, внешних effects в incremental model и cells в objectgraph нужны явные bridges, не переименование сущностей.

## Даты и сила свидетельств

Для RefactoringMiner фактически прочитан [arXivv2 от23.08.2024](https://arxiv.org/html/2403.05939v2). Author publication metadata указывает TOSEM Feb2025; root отдельно подтвердил submissionhistory/acceptedTOSEM на arXiv, а не финальный journalissue. Семейство RefactoringMiner/RefMerge уже встречалось054; это подробное чтение конкретного метода, а не новая область.

[Nominal Adapton](https://www.cs.tufts.edu/~jfoster/papers/oopsla15.pdf) — OOPSLA2015; root проверил author publication/version/artifact metadata. [Foofah](https://web.eecs.umich.edu/~michjc/papers/jin_foofah_sigmod17.pdf) — SIGMOD2017, прочитаны алгоритм и ограниченная оценка. Их не называем recent2025–2026 papers.

Оценки источников отвечают на разные вопросы: точность Java mappings; incremental update workloads; небольшой study/table-transformation benchmark. Это **не наши результаты**, не SQL correctness, не ускорение текущего Analyzer и не оценка proposedtransfer. Видимость repo/VM не означает проверенную установку; артефакты не запускались.

Root также обновил живую проверку GitHub: последний default-branch commit по-прежнему7924e9d, совпадает с используемым source snapshot. Это проверка актуальности исходного контекста, не выполнения проекта.

## Следующий шаг

Сформулировать три разных механических гипотезы на основе этих методов и задач082, не соединяя всё в одну систему. Указать, что меняется в построении correspondence, reuse или recipe, и что нужно дополнительно в target domain. Сохранить отдельные варианты083; не запускать автоматически code/artifact audit, fixture collection или benchmark.

Карточки с exactreadscopes/evaluation/baselines: [program changes](evidence/084-program-change-method.json), [incremental dependencies](evidence/084-incremental-dependency-method.json), [interactive specification](evidence/084-interactive-specification-method.json). [Root metadata](evidence/084-metadata-check-root.json), [live source head](evidence/084-source-head-root.json), [JSON-синтез](method-breadth-084.json).

Победитель не выбран, научная новизна не установлена. Основной проект, его тема и сервисы не изменены.

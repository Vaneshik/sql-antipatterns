# Три механические гипотезы085

Синтез трёх методов084 и задач082–083. Это выполненная проработка **операций, входов, результата и критериев опровержения**, а не реализация или эксперимент. Победитель не выбран.

| Гипотеза | Конкретное изменение | Когда оно может быть лишним |
| --- | --- | --- |
| **Продолжение старого диагностического долга** | Сохранить qualified old/new relations; по явно выбранной capacity policy решать, какой successor наследует разрешённое исключение. Выбор одного successor меняет dispositions конкурирующих копий | Native gate+готовый matcher+та же policy/обычный constraint solver уже могут выполнять всё это |
| **Редактирование → идентичность вычислений** | Один fork/extract edit задаёт, какие upstream nodes остаются общими и какие downstream copies независимы; документ и карта runtime identities меняются вместе | Native graph editor с persistent IDs/share/copy уже даёт правильную карту; runtime reuse сам по себе не вклад editor |
| **Требования → выбор преобразования** | Явные identity/multiplicity requirements участвуют в eligibility/pruning PBE candidates и выборе уточняющего примера | Обычный constrained PBE с теми же summaries/constraints и active examples может быть функционально идентичен |

## Примеры, которые действительно меняют действие

**Диагностика.** При авторской политике «одно старое исключение — не более одного продолжения» копирование одного фрагмента в два места не разрешает автоматически оба warning. Выбор одного потребляет доступное продолжение. При слиянии двух eligible старых occurrences в одну disposition может быть одинаковым независимо от predecessor identity — тогда уточнять именно identity незачем. Это следствия выбранной policy, не факты реального проекта и не универсальное правило команды.

**Вычислительный документ.** Автор сохраняет normalization stage общим, а presentation/calculation steps делает независимыми. Операция должна породить именно смешанную карту идентичностей, а не скопировать все имена или переименовать всё. Дальше работает готовый named runtime. Неизменное имя не разрешает использовать устаревшее значение после изменения аргументов.

**Подготовка таблицы.** Простой пример содержит одну строку на запись, но будущие inputs могут иметь несколько tag rows. Owner задаёт «одна output row на объявленный record key, все tags сохранены». Тогда recipe, верный на простом примере, может не соответствовать заявленному output unit. Промежуточное расширение строк само по себе не ошибка: допустимый последующий group/collect может его устранить. Pruning требует обоснования относительно оставшейся grammar/budget; UNKNOWN не превращается в доказательство.

Все эти ситуации **авторские и не исполнялись**. Они проясняют гипотезы, но не являются независимым benchmark или измеренной пользой.

## Что заимствовано и что остаётся проверить

Refactoring-aware mapping и070decision stability, named incremental computation и constrained synthesis — существующие компоненты. Предложенные слои — квалификация/распределение продолжений, edit-to-identity translation и применение заявленных obligations при поиске. Само их перечисление не доказывает нового алгоритма.

Сильный baseline получает те же policy, correspondences, identity choices, summaries и examples. В частности нельзя приписать editor ускорение готового runtime, а constraint layer — преимущество над намеренно лишённым ограничений synthesizer. Полный setup/review cost также относится к задаче.

Root отдельно проверил границы заявок: максимальное число разрешённых продолжений — нормативная preference, не восстановленная историческая истина; named identity не равно cache validity; finite example fit не равно soundness effect summaries или уникальное намерение пользователя. Подробности в [root review](evidence/085-claim-boundaries-root.json).

Прямой demand anchor сильнее всего у gradual adoption. Computational-document сценарий — adjacent reframe аналитического copy task; preparation scenario авторский, а не реальный Zotero migration request. SQL mapping, external effects и linked-object permissions автоматически не покрываются.

Следующий шаг — ограниченное сравнение с готовыми операциями в трёх разных областях. Если операция уже есть, сохранить reuse, **не вырезать из неё всё меньшую микрофичу ради новизны**. Прототип/fixtures/userstudy автоматически не назначаются; все более широкие альтернативы сохранены.

Карточки: [diagnostic correspondence](evidence/085-diagnostic-correspondence-hypothesis.json), [computation document](evidence/085-computation-document-hypothesis.json), [example preparation](evidence/085-example-preparation-hypothesis.json). [JSON-синтез](mechanical-hypotheses-085.json).

Новых первоисточников в085 не читали. Основной проект и сервисы не изменены; алгоритмы и benchmarks не запускались.


Актуализация086: [closest readyoperations](ready-operation-comparison-086.md) занимают основную matching/extraction/constrainedsearch механику085. Возможны reuse/integration/empiricaloutcomes; более узкие noveltyrescue не создаются. Далее broadlandscape refresh.

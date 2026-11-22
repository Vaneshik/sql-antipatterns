# Варианты ВКР: текущая карта

Актуальная широкая сверка: [общая карта105](thesis-landscape-105.md).

Актуальная общая карта: [087 — разные задачи и готовые опоры](thesis-landscape-087.md). Актуальное следующее действие — в [state.json](state.json); [096](original-option-methods-096.md) содержит последние механизмы и correction оценки.


Актуальный [портфель шести разных outcomes075](thesis-portfolio-075.md) пересматривает вклад/оценку; исходные подробные варианты ниже сохранены.

Ниже — исторический срез061; актуальные изменения представлены в [карте087](thesis-landscape-087.md) и [096](original-option-methods-096.md). Это альтернативы с разной зрелостью, не девять новых методов и не выбранная roadmap. Исходная ВКР — SQL/RelNode-анализ в DBeaver; часть вариантов существенно меняет архитектуру и пользовательскую задачу.

| Задача | Статус в срезе061 | Основание |
|---|---|---|
| Диагностика DB-тестов | Guided reruns уже существуют; DB-specific отличие неопределённо | [Подробности](evidence/057-prior-art-developer.json) |
| Порядок советов в SQL review | Известный SE treatment; возможен эмпирический перенос | [Подробности](evidence/057-prior-art-developer.json) |
| Перенос контекста между видами | Native mappings известны; остаточная UX-гипотеза | [Подробности](evidence/057-prior-art-context.json) |
| Review связей по влиянию на решение | Query-aware utility/VPI известны; узкая цель не доказывает новизну | [Подробности](evidence/057-prior-art-linkage.json) |
| Обезличенное воспроизведение | Partial substitution demand064; нужны policy и независимый failing-repro oracle | [Подробности](evidence/056-thesis-challenge.json) |
| Разнообразные примеры выдачи | MMR/faceted sampling известны; task anchor отсутствует | [Подробности](evidence/056-thesis-challenge.json) |
| Перенос настроек параметра | Core composition покрыта CUE; SQL policy/UI benefit не проверен | [Подробности](evidence/061-configuration-prior-art.json) |
| Контракт аппроксимации | HAC/AQP core уже есть; cross-method explanation — непроверенная интеграция | [Подробности](evidence/061-accuracy-contract-prior-art.json) |
| Готовность обработки | Native scope/check explanations уже есть; нельзя менять operational semantics | [Подробности](evidence/061-readiness-prior-art.json) |

Сначала проверять полезное действие человека, затем готовый comparator и своё конкретное отличие. Отдельно оценивать научную новизну, инженерный вклад и измеренную пользу. Controlled author tasks допустимы, если требования и ожидаемые свойства заданы независимо от вывода оцениваемого инструмента; перенос на естественные задачи проверяется отдельно.

[Три конкретные идеи060](reports/060.md). [Полная карта с историей исправлений](thesis-options.json). [Следующее действие](state.json).

[Широкий реестр задач](breadth-register.md) сохраняет053 направления, не развернутые в эквивалентные текущие карточки. [Прямые ready-механизмы061](reports/061.md).

[062: обучение, usage discovery и групповые scan caps](reports/062.md) обновляет широкий реестр; неполный demand fit не превращён в дополнительные подробные темы.

[063: population scope, field continuity и actor attribution](reports/063.md) обновляет широкий реестр. Связанный вопрос о comparison basis в JSON — авторская гипотеза, не новый доказанный метод или выбранная тема.

[064: production waits, context handoff и замена данных](reports/064.md) обновляет широкий реестр и native baseline комбинации063. Полноценные independent task oracles всё ещё не получены.

Дополнение065: [публичный reporter repro на заменяющих данных](evidence/065-substitution-materials.json) даёт конкретную внешнюю спецификацию, но не проверенную original/substitute equivalence. См. [сводку трёх outcomes](reports/065.md).

Контексты066: [права получателя, перенос окружения и изменение бизнес-метрики](reports/066.md). Это exploratory варианты с сильными overlaps, не три принятые подробные формулировки или новых метода.

Контексты067: [доступность, параллельные правки, возвращение к анализу](reports/067.md). Parallel edits уже предложены054; нет трёх новых методов. [Актуальная очередь](current-question-queue.json).

[Механизмы068](mechanisms-068.md): student-model teaching, sequential repro reduction, fork/replay. Это альтернативные integration/empirical hypotheses; известные основы и повтор045 сохранены.

[Проверка069](mechanism-comparison-069.md): broad tutoring/reduction/branching известны; current runnable availability и measured usefulness не подтверждены. Никакая ветка не выбрана автоматически.

[Действия и probes070](reports/070.md): STOP/component review, RAW/comparable choice, trusted job receipt correlation. Предшествующие baselines сохранены, механизмы не реализованы и польза не измерена.

[Выборы071](reports/071.md): budget scope, next legacy evidence и period selection. Engineering/empirical hypotheses, без установленной algorithm novelty или measured utility.

[Свежие методы072](recent-methods-072.md) дают другие direct baselines и transfer hypotheses; current runtime/artifact availability и SQL benefit ещё не установлены.

[Артефакты073](artifact-readiness-073.md): public prompt/config/spec availability проверена отдельно от complete oracle и executable closure; Drive route-specific failure исправлен.

[Проверки074](reports/074.md): реальные finite PG/Python captures на замороженных авторских contracts. Их доступность не задаёт победителя; learning/repair/search benefit не измерен.

[Demand/task-fit076](demand-fit-076.md) уточняет три ветви портфеля, не объединяя broad task presence, exact fit и utility.


Актуализация078: [широкая карта12направлений](breadth-reset-078.md). По прямой корректировке пользователя — другие проблемы и методы до углубления; SQL-проект не жёсткая граница,077 отложен. Новизна/польза не установлены.


Актуализация079: [security/reliability/research work](breadth-comparison-079.md). Шесть дополнительных предметных задач и три уже знакомых research jobs с готовыми опорами; не девять доказанно новых тем. Далее сопоставление078–079, без автоматического audit/fixtures/experiment.


Актуализация080: [шесть исследовательских постановок](research-framings-080.md). Синтез078–079: directproject vs broaderreframe, с changedoperation и сильным baseline;071readiness возвращена в историю. Далее ограниченное сравнение нескольких методов, без выбора/автоматического углубления.


Актуализация081: [closest ready methods](closest-solutions-081.md) существенно усиливают baselines и ограничивают общую заявку080. Локальные приращения остаются гипотезами; далее широкий поиск задач, не автоматическое углубление микрофич.


Актуализация082: [реальные task anchors](observed-needs-082.md) расширяют поиск: adoption, dependency rebuild, delivery maintenance, linked-workset transfer и human-agent wait. Не шесть доказанных gaps/новых семей; далее разные конструктивные постановки без автоматического depth.


Актуализация083: [четыре разных outcomes](opportunity-comparison-083.md) из082 taskanchors. Nativeadoptionbaseline усилен, durablewait — readyreuse, subscriptions остаются отдельной authorityзадачей. Далее freshmethodbreadth без автоматического prototype.


Актуализация084: [три алгоритмических донора](method-breadth-084.md). Correspondence/declaredidentity/examplegoal не взаимозаменяемы; actualreadversions/исторические даты сохранены. Далее разные constructivehypotheses, без автоматического artifactaudit/benchmark.


Актуализация085: [три operation-level гипотезы](mechanical-hypotheses-085.md). Candidate correspondence allocation, edit→identity map и requirement-aware synthesis; readybaseline может бытьэквивалентен. Это завершённый authoredsynthesis, не implementation/experiment.


Актуализация086: [closest readyoperations](ready-operation-comparison-086.md) занимают основную matching/extraction/constrainedsearch механику085. Возможны reuse/integration/empiricaloutcomes; более узкие noveltyrescue не создаются. Далее broadlandscape refresh.

# Широкий реестр задач

Актуальная широкая сверка: [общая карта105](thesis-landscape-105.md).

Актуальная общая карта: [087 — разные задачи и готовые опоры](thesis-landscape-087.md). Актуальное следующее действие — в [state.json](state.json); [096](original-option-methods-096.md) содержит последние механизмы и correction оценки.


Обновлено по076. Сохраняет десять053 задач рядом с подробными вариантами; это не десять новых методов или доказанных gaps. Последние отдельные screens отмечены ниже. Не развернуто не означает отвергнуто, partial task anchor не равен validated evaluation set.

| Задача | Связь с подробной картой | Последняя отдельная проверка |
|---|---|---|
| Сопоставление реальных сущностей | Есть более узкая подробная карточка. Есть более узкая карточка review по последствиям для решения. | Текущее сопоставление ограничено053 и подробной картой |
| Изменение популяции данных и результата | Нет эквивалентной подробной карточки. Не подменять статистикой точности приближённого агрегата. | [063](evidence/063-population-change-task.json) — Historical direct subset/window interpretation request; no SQL/model fault demonstrated |
| Историческая идентичность полей при изменении схемы | Нет эквивалентной подробной карточки. Использование field IDs в другой идее не покрывает schema-evolution задачу. | [063](evidence/063-field-history-task.json) — Contributor request for undelete under original ID; not reproduced data loss |
| Атрибуция доступа по audit records | Нет эквивалентной подробной карточки. Не то же самое, что диагностика сбоя DB-теста. | [063](evidence/063-audit-attribution-task.json) — Direct shared-service-account end-user attribution and authorization request; duplicate closure not implementation |
| Данные для приватного воспроизведения | Есть более узкая подробная карточка. Сохранена ранняя карточка; проверенной пользы/политики нет. | [064](evidence/064-sanitized-repro-task.json) — Direct maintenance need retain repro capability while retiring real-data dev copies; no specific failing SQL sharing case |
| Выбор действия при ожидании запроса | Нет эквивалентной подробной карточки. Production wait-context не покрывается CI test-order расследованием. | [064](evidence/064-production-wait-task.json) — Historical direct production/dev lock-investigation demand; no complete incident history |
| Бюджет сканирования облачного запроса | Нет эквивалентной подробной карточки. Отдельный результат: контролируемое выполнение под бюджет, не точность агрегата. | [062](evidence/062-query-budget-task.json) — Maintainer-relayed customer per-group cap request; reported billing event unverified |
| Обучение самостоятельному чтению SQL | Нет эквивалентной подробной карточки. Review решения и обучение с переносом навыка оцениваются отдельно. | [062](evidence/062-learning-task.json) — Historical direct question about decomposing SQL; not current prevalence or team-onboarding evidence |
| Передача цели и допущений SQL коллеге | Нет эквивалентной подробной карточки. Advice timing — смежная постановка, не покрытие knowledge handoff. | [064](evidence/064-knowledge-handoff-task.json) — Historical direct sharing/context-discussion need; full assumptions/open-question handoff unproven |
| Поиск назначения, потребителя и владельца legacy SQL | Нет эквивалентной подробной карточки. Навигация к источнику знания отличается от копирования параметров. | [062](evidence/062-legacy-discovery-task.json) — Direct demand for observed dashboard usage; purpose/accountable-owner need not established by this case |

Смежная тема не закрывает другой пользовательский результат. Закрытие issue не подтверждает implementation; отсутствие события или metadata не доказывает отсутствие действия/потребности.

[Последний обзор064](reports/064.md). [063](reports/063.md). [062](reports/062.md). [Подробные варианты](thesis-options.md). [JSON](breadth-register.json). [План](research-plan.md).

## Материалы для оценки065

- [BREADTH-LEARNING](evidence/065-learning-materials.json) — External construction tasks and partial output shapes; not a ready reading-transfer instrument.
- [BREADTH-HANDOFF](evidence/065-handoff-materials.json) — Callisto establishes prior handoff study design; full task bundle not obtained in bounded attempt.
- [BREADTH-SANITIZE](evidence/065-substitution-materials.json) — Pinned public replacement repro and external expected display; runtime and original-pair equivalence unverified.

Это отдельная пригодность материалов, не выбор темы или оценка её важности. [Сводка065](reports/065.md).

## Контексты066 вне названий исходной десятки

- [Передача аналитического артефакта получателю с другими правами](evidence/066-access-collaboration.json) — Cross-cutting variant; delivery demand stronger than collaborative-editing fit
- [Приёмка переноса запроса между окружениями и диалектами](evidence/066-sql-portability.json) — Distinct deployment decision; known native translator and consumer-contract overlap
- [Выбор версии бизнес-метрики для разных целей отчёта](evidence/066-metric-evolution.json) — Demand request present; concrete formula-change/migration outcome missing; converter lead rejected

Пересечения сохранены; не увеличивать число независимых задач/методов по числу новых названий. [Отчёт066](reports/066.md).

## Контексты067 и проверка повторов

- [Невизуальная работа с SQL и структурой плана](evidence/067-accessible-understanding.json) — Partial demand: result text/execution, not semantic narration
- [Согласование параллельных SQL-правок](evidence/067-concurrent-query-edits.json) — Exact task already054; demand screen unclosed, sequential promotion misfit retained
- [Возвращение к собственным аналитическим решениям](evidence/067-analysis-resumption.json) — Rationale-note demand present; logged resumption outcome absent; notes/provenance native baseline

[Отчёт067](reports/067.md). [Актуальная очередь](current-question-queue.json).

[Три механизма068](mechanisms-068.md) привязаны к retained задачам, а не добавлены как три новые семьи.

[Прямые ready mechanisms069](mechanism-comparison-069.md) уточняют068 без добавления новых семей.

[Три действия070](mechanisms-070.md): entity review, population comparison, attribution. [Три finite probes](experiments/070/README.md) проверяют границы на авторских fixtures; это не новые семьи или utility results.

[Выборы071](mechanisms-071.md): scope-specific budget controls, legacy evidence step, permitted input period. Native primitives остаются baseline, новых семей не добавлено.

[Три свежих механизма072](recent-methods-072.md): contrast choice, stateful diagnosis, end-to-end pipeline quality. Новая библиография не означает три новые task families.

[Материалы073](artifact-readiness-073.md): три partial readiness states, без новых task families или utility claims.

[Контракты/captures074](transfer-contracts-074.md): три finite проверки разделяют observable correctness, proxy и utility; нового семейства/новизны не заявляют.

[Портфель075](thesis-portfolio-075.md) — шесть разных outcomes для сравнения, не исчерпывающий список и не новые семьи. Прежние варианты не отвергнуты.

[Task-fit076](demand-fit-076.md): source contexts не считаются новыми families или utility results.


Актуализация078: [широкая карта12направлений](breadth-reset-078.md). По прямой корректировке пользователя — другие проблемы и методы до углубления; SQL-проект не жёсткая граница,077 отложен. Новизна/польза не установлены.


Актуализация079: [security/reliability/research work](breadth-comparison-079.md). Шесть дополнительных предметных задач и три уже знакомых research jobs с готовыми опорами; не девять доказанно новых тем. Далее сопоставление078–079, без автоматического audit/fixtures/experiment.


Актуализация080: [шесть исследовательских постановок](research-framings-080.md). Синтез078–079: directproject vs broaderreframe, с changedoperation и сильным baseline;071readiness возвращена в историю. Далее ограниченное сравнение нескольких методов, без выбора/автоматического углубления.


Актуализация081: [closest ready methods](closest-solutions-081.md) существенно усиливают baselines и ограничивают общую заявку080. Локальные приращения остаются гипотезами; далее широкий поиск задач, не автоматическое углубление микрофич.


Актуализация082: [реальные task anchors](observed-needs-082.md) расширяют поиск: adoption, dependency rebuild, delivery maintenance, linked-workset transfer и human-agent wait. Не шесть доказанных gaps/новых семей; далее разные конструктивные постановки без автоматического depth.


Актуализация083: [четыре разных outcomes](opportunity-comparison-083.md) из082 taskanchors. Nativeadoptionbaseline усилен, durablewait — readyreuse, subscriptions остаются отдельной authorityзадачей. Далее freshmethodbreadth без автоматического prototype.


Актуализация084: [три алгоритмических донора](method-breadth-084.md). Correspondence/declaredidentity/examplegoal не взаимозаменяемы; actualreadversions/исторические даты сохранены. Далее разные constructivehypotheses, без автоматического artifactaudit/benchmark.


Актуализация085: [три operation-level гипотезы](mechanical-hypotheses-085.md). Candidate correspondence allocation, edit→identity map и requirement-aware synthesis; readybaseline может бытьэквивалентен. Это завершённый authoredsynthesis, не implementation/experiment.


Актуализация086: [closest readyoperations](ready-operation-comparison-086.md) занимают основную matching/extraction/constrainedsearch механику085. Возможны reuse/integration/empiricaloutcomes; более узкие noveltyrescue не создаются. Далее broadlandscape refresh.

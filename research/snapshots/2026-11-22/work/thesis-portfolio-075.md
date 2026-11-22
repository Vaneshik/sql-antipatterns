# Шесть разных вариантов ВКР

Обновление076: [проверка реальных задач](demand-fit-076.md). Investigation получил конкретный prepared-execution task; downstream quality — broader import reconciliation, exact document fit остаётся partial; review task и harmful-adoption evidence разделены.

Актуализация075. Это альтернативы по результату для пользователя, а не шесть новых методов. Ни одна тема не выбрана. Все опираются на готовые решения; самостоятельный вклад пока преимущественно инженерный или эмпирический, а польза не измерена.

| Что улучшить | Что взять готовым | Возможный вклад | Расстояние от нынешнего проекта |
|---|---|---|---|
| Самостоятельно понимать новый SQL | Step trace, SQL-Tutor, contrastive explanations | Проверить эффект привязанного к этапам контраста | Среднее: нужна учебная оценка |
| Верно проверять текущую рекомендацию | Нынешний preview/diff + известные human-first treatments | Оценить вредные принятия, ложные отказы и цену deliberation | Ближе: уже есть recommendation workflow |
| Передать воспроизводимый сбой | SQLreduce/ddmin, client regression recipe | Сохранить нужный симптом и контекст с меньшими затратами | Среднее–большое: нужен replay/reset |
| Расследовать инцидент, сохранив задачу workload | Native diagnostics + adaptive runbook, DiagDBench design | Снизить неподдержанные ремонты и смысловые подмены | Большое: нужно состояние/история |
| Выбрать правильную область сравнения | Datafold/Evidently, paired SQL extraction | Предотвратить незаметную смену вопроса при cohort alignment | Среднее–большое: paired data/question |
| Оценить document-to-record-to-aggregate цепочку | MOAR или fixed full-pipeline enumeration | Изучить proxy errors и полный downstream task outcome | Большое: источники/labels/pipelines |

## 1. Понимание нового SQL без подсказки

После разбора человек объясняет другой запрос без viewer: входные строки, группы и связь этапов. Есть исторический запрос о трудности чтения сложного SQL; спрос именно на teachable agent не установлен. Новый student model или контраст сами по себе не новы — SQL-Tutor/Betty/CHI2025 занимают эти механизмы.

Текущие plan/explanation surfaces можно использовать для узкого поддержанного подмножества. Вклад-гипотеза — сравнить stage-linked contrast с equally informative trace, expert card и actual-answer foil. Минимальная валидная оценка требует новых reading tasks, initial-skill control, людей и fixed rubric.074 проверил только SQL oracle и non-diagnostic negative control; он не измерил обучение. Отказ от идеи обоснован, если native/expert вариант не хуже и дешевле или contrast приписывает человеку неизвестную ошибку. [Карточка](evidence/075-portfolio-understanding.json).

## 2. Проверка рекомендации здесь и сейчас

Пользователь принимает применимое исправление, отклоняет неподходящее либо запрашивает действительно нужный контекст. Это immediate review quality, а не будущий навык. В коде уже есть advice, original/candidate diff и apply workflow. Прямого SQL-specific запроса о вредной зависимости от советов пока нет.

Проверяемый вклад — известный optional initial-judgment treatment на независимо заданных SQL applicability tasks, а не новый порядок human/AI взаимодействия. Comparator получает те же требования, diff, explanation и checklist. Нужен controlled reviewer pilot: harmful acceptance, useful acceptance, false rejection, justified context request и полное время.074 DISTINCT-amount fixture — лишь возможный development case. Если обычное review не хуже или шаг закрепляет первоначальную ошибку, идея не выигрывает. [Карточка](evidence/075-portfolio-understanding.json).

## 3. Воспроизводимый отчёт с сохранённым симптомом

Автор передаёт maintainer меньший SQL/application recipe, где повторяется конкретный сбой. Observable065 даёт public action/data replacement report, но maintainer не воспроизвёл; этот case не закрыт для benchmark. Публичная замена не доказывает эквивалентность приватному оригиналу или анонимность.

Брать SQLreduce/ddmin; для browser/cache нужен соответствующий symptom evaluator/reset. Возможный вклад — интеграция контекста и эмпирическое сокращение полной preparation/replay стоимости. Минимум — сначала стабильный initial replay, затем тот же predicate/setup/groups всем comparators и final symptom check. Эта ветка ещё не выполняла reduction/client runtime. Если готовый reducer с тем же evaluator/manual recipe достаточен, новый алгоритм не нужен. [Карточка](evidence/075-portfolio-developer.json).

## 4. Расследование состояния БД

Сохранять original workload, связывать observations с вопросами и отдельно review query/environment changes. DBeaver lock-investigation request064 — реальный demand anchor, но не complete incident/root-cause trace. DiagDBench даёт existing stateful design, не новый метод и пока не inspected executable case.

Возможный вклад — workflow/empirical сравнение против native adaptive runbook с теми же observations, permissions и ordinary regressions.074 реально выполнил конечную проверку output preservation; он не исследовал anomaly, repair causality или latency. Для пользы нужен отдельный closed stateful task и ожидаемые next-action/repair outcomes. Если native runbook достигает того же дешевле, остаётся reuse. [Карточка](evidence/075-portfolio-developer.json).

## 5. Основание аналитического сравнения

Аналитик явно выбирает: изменение фактической популяции или общей когорты/окна. Сезонный subset вопрос Evidently063 подтверждает interpretation difficulty, но не полезность нашей interaction. Datafold уже принимает paired queries/filters/mappings.

Предлагаемое дополнение сохраняет RAW и COMPARABLE recipes и делает исключения явными. Вклад может быть эмпирическим: правильная recipe под фиксированный вопрос, полные усилия и ошибки silent conditioning.070 выполнил только finite арифметику RAWdelta3/10 против common-location0, без causal claim. Нужны независимые task/data pairs; при равенстве native saved comparisons+checklist следует использовать их. [Карточка](evidence/075-portfolio-analyst.json).

## 6. Качество данных до SQL-агрегата

Проверять не только извлечённую строку или итоговый count, а требуемый identity/status set и downstream result. Это далеко от обычного SQL smell detector. Основа — method/workload grounding MOAR, не наш прямой firsthand SQL-consumer запрос; whole-pipeline evaluation уже реализована авторами.

Возможный вклад — исследовать, какие proxies меняют выбор корректного pipeline на independently labelled tasks. Сильный comparator — native MOAR или маленькая fixed enumeration с теми же labels/budget.074 показал на четырёх authored outputs расхождение proxy, count и full correctness; ни actual MOAR bug, ни optimization benefit не измерены. Если standard set/count checker достаточен и нового материала нет, тема рискует остаться тривиальной демонстрацией. [Карточка](evidence/075-portfolio-analyst.json).

## Связь с существующим проектом и другими вариантами

[Bounded static inspection](evidence/075-project-reuse-root.json) подтверждает capture выбранного SQL/JDBCschema, оригинальный и оптимизированный logical plan/tree/rules/properties, DiffNode и apply/current-source gating. Текст UI сообщает об Undo. Это source wiring, не сегодняшний end-to-end запуск или полный аудит наличия модулей.

[Прежняя подробная карта](thesis-options.md) и [широкий реестр](breadth-register.md) сохранены. Flaky-test triage не заменён incident investigation; filter transfer не равен population choice; privacy-preserving substitution не равен symptom reproduction. Entity review, diverse examples, parameter adaptation, approximation и readiness не отвергнуты из-за отсутствия в этой шестёрке. Связи записаны в [JSON](thesis-portfolio-075.json).

Шестёрка не ранжирована по лёгкости fixtures. Следующий исследовательский шаг — закрывать слабый direct demand/task fit для review, stateful diagnosis и downstream-quality на уже собранных cases, с bounded primary follow-up при необходимости. Ни одного человека не контактировать автоматически; не подменять задачу похожим engine bug.

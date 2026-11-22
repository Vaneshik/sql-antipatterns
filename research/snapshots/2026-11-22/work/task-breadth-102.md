# Другие аналитические задачи — 102

Три задачи вне последней шестёрки гипотез. Источники дают разные свидетельства: исследовательские сессии, benchmark/application context и историческую публичную дискуссию. Это не три новых семейства, не shortlist и не репрезентативная оценка спроса.

| Конечная задача | Откуда известна | Готовый процесс / возможная адаптация | Предел |
| --- | --- | --- | --- |
| Невизуально выбрать поля, создать представление и исследовать сравнение/тренд | [Umwelt: пять BLV experts, exploratory analysis+authoring sessions; actual activities и firsthand reports. Авторский Gapminder walkthrough отдельно.](https://vis.csail.mit.edu/pubs/umwelt.pdf) | Native Umwelt structured editor→linked text/audio/visual views→subset→values→edit specification. Для числового вопроса accessible table/script может быть достаточен. **Авторская гипотеза:** SQL result snapshot с явно заданными fields/units/keys→редактируемая specification готового viewer и выбранный subset. | Не independent task-completion benchmark; были prompts/editor difficulties. Current AT/browser/software revision не проверены; logical plan не заменяет result data. [Scope](evidence/102-nonvisual-action-sol.json) |
| Распределить общий ресурсный бюджет между попытками обучения и получить требуемую модель | [FLAML: author application context selectivity models и benchmark53datasets; не firsthand user issue и не наша deployment/field study.](https://proceedings.mlsys.org/paper_files/paper/2021/file/1ccc3bfa05cb37b917068778f3c4523a-Paper.pdf) | Native task/metric/split/search space→overall budget→adaptive trials→chosen model/log→save/predict; retraining scope задаётся явно. **Авторская гипотеза:** Из явно заданного whole-task deadline и конечного артефакта создать recipe с выделенными стадиями завершения; использовать готовый search. | Estimated improvement cost не hard deadline; search/process scope не end-to-end setup/retrain/serialization. Seconds не monetary budget, validation winner не test guarantee. [Scope](evidence/102-resource-planning-sol.json) |
| Сохранить или явно разделить смысл временного показателя после смены tracking | [Matomo9199: issue2015+first6/30comments; author repository MEMBER сообщает calculation/UI-description mismatch. Current FAQ прочитан отдельно; open status не current gap.](https://github.com/matomo-org/matomo/issues/9199) | Native reports+tracking definitions+expert raw-data recomputation; versioned measurement recipes/parallel series при необходимости. **Авторская гипотеза:** Сопоставить old/new event semantics с owner definition; выбрать common-definition recompute, parallel series либо definition break, если raw facts недостаточны. | Исторический код/rawpaireddata/acceptedfix/current noninteraction feature не проверены. Same schema/type не same construct; lower bounce не causal engagement improvement. [Scope](evidence/102-meaning-evolution-sol.json) |

## Что важно для возможной ВКР

**Невизуальный анализ.** Здесь результат — самостоятельно построить/изменить представление и завершить содержательное сравнение.095Jupyter navigation остаётся другой задачей. Umwelt уже даёт полноценный multimodal workflow; возможный SQL-result adapter — engineering hypothesis. Польза без sighted assistance требует будущей AT/user проверки.

**Ресурсное планирование.** Заранее определить конечный артефакт: search winner, retrained model или сохранённый готовый результат. Разделить бюджет поиска, учёт всей работы и денежные ограничения. FLAML уже распределяет trials; ручная/native экспертная подготовка не исключается из baseline.

**Эволюция смысла.** Автоматическая telemetry не обязана означать user interaction. Owner задаёт construct и event semantics; пересчёт общей series возможен лишь при достаточной raw history. Версия schema/модели сама по себе не восстанавливает смысл. Если фактов не хватает, нельзя делать вид, что series сопоставимы.

## Когда переиспользовать готовое

- **NV102-SELF-GUIDED-ANALYSIS**: Подготовленный dataset и native viewer уже позволяют завершить задачу; отдельный adapter не нужен. Существенная accessibility/analytics адаптация.
- **R102-BUDGETED-MODEL-SEARCH**: Обычные native fit/time_budget/retrain/save и expert notebook уже дают требуемую модель. Существенный model-building/tooling reframe.
- **ME102-INSTRUMENTATION-AND-METRIC-MEANING**: Неизменный tracking и чтение documented report уже покрываются native FAQ/reports; готовые models могут делать тот же recompute. Смежный measurement/data-quality workflow; RelNode не содержит tracking intent.

Root отдельно проверил [Matomo issue+первые6comments+currentFAQ](evidence/102-matomo-root-check.json): автор имеет repository association MEMBER; точную роль maintainer этим чтением не устанавливаем. Long-open issue не доказывает current missing feature. [Дополнительный2026comparative source](evidence/102-nonvisual-comparison-root.json) прочитан только на уровне авторского abstract/metadata: task accuracy без significant difference не означает equivalence систем; hardware и interaction design не изолированные модальности.

Ни runtime, ни модели, ни AT-тесты не запускались; benefit наших адаптаций не измерен. Для будущей оценки допустимы independently authored task contracts, с полной стоимостью подготовки/обучения/исполнения и теми же фактами у native baseline.

Следом — конструктивный перенос уже прочитанных механизмов в другие ранние задачи: приватное воспроизведение, понимание legacy и readiness входов отчёта. Перенос может оказаться бесполезным или уже готовым; это тоже результат. Последняя тройка не назначается следующей реализацией. [Полная карта097](thesis-landscape-097.md).

# Шесть постановок после сравнения с готовыми методами

Три Sol-агента выполнили ограниченное сравнение всех шести постановок080. Главный результат — **готовые baselines оказались существенно сильнее**, чем простой diff, macro или просмотр плана. Общие механизмы уже известны; возможные локальные приращения пока остаются гипотезами.

| Постановка080 | Ближайшая прочитанная опора | Как изменяется заявка |
| --- | --- | --- |
| Границы проверки SQL | Frama-C Eva33.0: source-bound property/alarms и навигация | Не новый принцип прозрачности анализа. Возможен SQL aspect/locus worklist; statement coverage не равно semantic-checker coverage |
| Проверка полезности candidate | pganalyze Workbooks MCP: baseline, variants, parameters, новые EXPLAIN ANALYZE | Не новый measurement workflow. Возможен простой адаптер exact Analyzer pair и явных условий сравнения |
| Изменение поведения каталога rules | ESLint RuleTester + Jest snapshot review | Diagnostic/fix contracts и intentional changes уже есть. Возможен scoped adapter, а не изобретение regression testing |
| Автоматизация по демонстрации | UiPath Delegate: recording, routine/skill, constant/input/lookup review, low-risk test | Parameterization и проверка до использования уже native. Возможная гипотеза — привязка контрастов к редактируемому decision block |
| Граница делегирования ИИ | Исходный FAccT2025 donor уже соединяет threshold, examples и allocation confirmation | Не добавление примеров к кривой. Возможная гипотеза — перевод желаемого назначения примера в допустимый диапазон правил и показ конфликта предпочтений |
| Сценарий → гарантии согласованности | Quelea2015: application contracts и механический выбор достаточного уровня | Не новый consistency selector. Возможна проверяемая сценарная формализация перед готовым классификатором |

Эта таблица не доказывает отсутствие пользы интеграции. Она снимает слишком общую заявку на новизну и уточняет, с чем сравнивать собственную идею. Недостающие данные сейчас не повод автоматически отклонять гипотезу.

## Существенные границы

Root независимо прочитал [текущую документацию pganalyze MCP](https://pganalyze.com/docs/mcp): Workbooks tools действительно запускают новый EXPLAIN ANALYZE через настроенный collector, создают варианты и parameter sets. Нужны write scope и setup; никакие account/MCP/DB операции в этом исследовании не выполнялись. Это capability evidence, не измеренная польза и не полный клиентский workload oracle.

Frama-C — концептуальный static-analysis baseline, а не готовый SQL-checker. Quelea — прочитанный исторический метод, а не проверенный современный runtime; Cassandra модель не подтверждает MongoDB mapping. UiPath документация подтверждает workflow продукта, а не нашу эмпирическую гипотезу. Метки ожиданий в тестах не доказывают правильность новых expectations.

Источники с actual read scopes: [coverage/history](evidence/081-coverage-history-closest.json), [measurement/delegation](evidence/081-measurement-delegation-closest.json), [release/automation](evidence/081-release-automation-closest.json). [Проверка root](evidence/081-primary-check-root.json), [JSON-синтез](closest-solutions-081.json).

## Сохраняем ширину

Уточнённые локальные гипотезы сохранены, **но не становятся автоматически следующими микроэкспериментами**. Иначе снова получилось бы сужение до частной детали ради новизны. Следующий широкий проход — реальные задачи пользователей developer tools, database/analytics workflows и human–AI automation/research work. Ищем разные желаемые действия и возможности переноса, а не только подтверждение придуманного интерфейса.

[Шесть постановок080](research-framings-080.md) и [исходная широкая карта078](breadth-reset-078.md) сохранены. Победитель не выбран; основной проект и тема не изменены. Новых прототипов, fixtures, user study или исполнения исследуемых методов нет.

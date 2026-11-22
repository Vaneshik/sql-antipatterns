# Что можно заимствовать из готовых систем

Шесть разных целых процессов, включая работу человека и внешние инструменты там, где они нужны. Установка и выполнение здесь не проверены. [Полные карточки](broad-ready-solutions-193.json).

| Работа | Готовая основа | Что заимствовать целиком |
| --- | --- | --- | --- |
| Расследование сетевого обмена | Zeek + Wireshark и инженер | PCAP→protocol logs→UID correlation, scripting и deployment |
| Сопровождение зависимостей релиза | Dependency-Track + native updater, CI и команда | Versioned CycloneDX inventory и recurring known-vulnerability analysis |
| Управляемая многошаговая работа | MagenticLite + человек | Browser/files, steer/approve/takeover и task completion workflow |
| Повторное использование исследования | Galaxy + domain expert | History→workflow→изменение входа/метода→запуск→share |
| Предметный язык и инструменты | Xtext + compiler/domain expert | Grammar/linking/editor, generator/validator и тесты |
| Исправление ресурсов приложения | Scalene + workload/tests и performance expert | CPU/memory/await profiling, storage/viewing и adaptive repair workflow |

## Расследование сетевого обмена

Условный вклад: Превращать выбранный разрешённый обмен в поддержанное regression/replay задание для владельца клиента.

Граница: Investigation-подвид; anomaly не root cause. Capture/replay contract и приложение не получены.

[Фактически прочитанный workflow, prerequisites, ограничения, источники и затраты](evidence/193-network-supply-ready-sol.json).

## Сопровождение зависимостей релиза

Условный вклад: Связать поддержанное обновление состава с пригодным release branch и project checks.

Граница: Сама платформа не заявлена автоматическим repair; vulnerability monitoring не подлинность бинарника и не безопасность всего кода.

[Фактически прочитанный workflow, prerequisites, ограничения, источники и затраты](evidence/193-network-supply-ready-sol.json).

## Управляемая многошаговая работа

Условный вклад: Исследовать пригодное продолжение после реального человеческого изменения с учётом уже выполненных effects.

Граница: Endpoint нужен отдельно; текущий Codex/Sol не объявлен таким endpoint. Возможность native продолжения не объявлена отсутствующей.

[Фактически прочитанный workflow, prerequisites, ограничения, источники и затраты](evidence/193-agents-research-ready-sol.json).

## Повторное использование исследования

Условный вклад: Создать предметный комплект задач продолжения исследования или сравнить whole reuse routes.

Граница: Linked fixtures/answer histories не получены; успешный повтор не scientific truth.

[Фактически прочитанный workflow, prerequisites, ограничения, источники и затраты](evidence/193-agents-research-ready-sol.json).

## Предметный язык и инструменты

Условный вклад: Предметный language product с runtime integration вместо собственного workbench.

Граница: Tutorial не произвольный completed compiler; предметная semantics и independently expected behaviors нужны отдельно.

[Фактически прочитанный workflow, prerequisites, ограничения, источники и затраты](evidence/193-language-performance-ready-sol.json).

## Исправление ресурсов приложения

Условный вклад: Сравнивать законченные application repairs по функции, ресурсам и полному труду.

Граница: Python profiling-подвид не whole autoscaling/cloud budget и не Java/DB profiler. AI suggestions уже native; endpoint опционален только для них.

[Фактически прочитанный workflow, prerequisites, ограничения, источники и затраты](evidence/193-language-performance-ready-sol.json).

MagenticLite — исследуемая готовая архитектура, а не запущенная через твою подписку Sol-служба. Доступ только через текущий Codex не устанавливает совместимость с её endpoint. Основной Scalene profiling/viewing описан как локальный, optional AI suggestions рассматриваются отдельно.

Когда готовый процесс уже решает задачу, reuse — допустимый результат. Неизвестная функция не объявляется отсутствующей; новое имя системы не становится новой научной темой. Новых запусков, установок или измерений пользы нет. [Разбор root](evidence/193-review-root.json), [проверка актуального README](evidence/193-source-check-root.json), [общая карта](thesis-landscape-191.md).

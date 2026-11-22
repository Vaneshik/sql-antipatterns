# Шесть условных концепций ВКР

После [широких направлений168](breadth-directions-168.md), [контекстов169](broad-contexts-and-competitors-169.md) и [инженерных задач170](engineering-breadth-170.md) три Sol-агента подготовили по2концепции. Каждая прошла одну текстовую критику и редакцию. Это разные возможные результаты, не6доказанно новых методов. Тема не выбрана.

| Концепция | Самостоятельный результат | Собственное предположение |
| --- | --- | --- |
| Восстанавливаемое окружение как поставляемый продукт | Генератор и исполнитель recovery-пакета для поддерживаемых Linux-конфигураций: исходное состояние, зависимости создания объектов, native backups и target-specific действия. Итог — рабочее окружение; здесь не реализовано. | Отделённое от backup layout описание реконструкции позволит менять цель и способ переноса без повторного ручного восстановления скрытых предпосылок. Предполагаемый выигрыш — меньше пропусков prerequisites и повторных попыток, не новый backup format. |
| Поисковый сервис, выбирающий способ работы с правами | Backend-компонент с единым search API, адаптерами search/authorization и несколькими планами. Результат — сервис и сравнение архитектур, не новый язык политик. | Разная query selectivity и форма прав делают единственный порядок невыгодным для всего портала. Выбор плана по текущей работе может уменьшить поиск/authorization без ухудшения выдачи. Если expert tuning уже достаточно — executor не нужен. |
| Сопровождение семейства поставляемых конфигураций программного продукта | Редактируемый проект семейства: модель возможностей связана с обычными рецептами сборки, упаковки и проверки. Результат изменения — обновлённые конфигурационные файлы для штатного build/CI. | Разработчик меняет возможность семейства вместо независимого исправления клиентских рецептов. Гипотеза: связанные изменения рецептов/проверок уменьшают забытые варианты с учётом поддержки модели. Generic операция известна; наша реализация и польза ещё не показаны. |
| Переносимость поведения приложений при смене платформы хранения | Сравнение целых путей миграции и классификация условий сохранения/потери возможностей приложения. Повторно используемые материалы поддерживают выводы, создание корпуса не самоцель. | Сравнивать стратегии по заранее заданным работам потребителя и разрешённым изменениям состояния. Гипотеза: выбор иногда отличается от ранжирования по загрузке/скорости и связан с зависимостью возможностей от данных. Это исследовательский вопрос, не новый migration wizard. |
| Мастерская смены исследовательского вопроса, когда прежний поиск перестал быть полезным | Рабочая среда для исследования альтернативных постановок одного вопроса. | Явная работа с причинами отказа от постановки и переносом полезных результатов уменьшает повторное исследование уже отвергнутых направлений и помогает выбрать содержательно различимый маршрут. |
| Учебная мастерская перехода от совета наставника к самостоятельному инженерному решению | Среда для подготовки и прохождения траектории от конкретного затруднения к самостоятельному переносу решения. | Если переходы между задачами строятся вокруг конкурирующих объяснений ученика, а не только внешнего сходства кода, снятие поддержки лучше выявляет и устраняет непереносимое понимание. |

Что уже можно заимствовать:

- **Реконструкция Linux:** [ReaR](https://relax-and-recover.org/about/) прямо описывает воссоздание дисковой структуры, восстановление данных и установку загрузчика на целевой машине. Общий механизм уже готов; остаются возможная предметная доработка и исследование применимости. Конкретная совместимость не проверена.
- **Семейства конфигураций:** [FeatureIDE](https://featureide.github.io/) уже связывает модель возможностей, конфигурации, генерацию и проверки продуктов. Собственный generic pipeline здесь не заявляется.
- **Поиск с правами:** готовые [архитектуры OpenFGA](https://openfga.dev/docs/interacting/search-with-permissions) остаются полной основой; возможный вклад executor и условий выбора ещё надо обосновать.
- **Миграция приложений:** conversion/load, функциональные проверки и cutover уже известны. Здесь сформулирован самостоятельный эмпирический вопрос, не новый мастер миграции.
- **Исследовательская работа и обучение:** полные research-agent/discovery и mentoring/peer-instruction процессы — готовые конкуренты. Сам факт новой интерфейсной организации не доказывает пользу.

Для каждой концепции сохранены полный конкурент, нужные независимые материалы и отрицательный исход: [JSON](broad-thesis-concepts-171.json). Доказательств собственного выигрыша и исследований с участниками пока нет.

Проверка и ограничения:

- 6 authored concepts and6 actual draft→critique→revision text sequences. Text stages are not18ideas, and corrections are not all substantive pivots. Some primarily clarify an engineering/empirical contribution or reduce a novelty claim.
- Reconstruction and configurable products have direct whole ready counterparts ReaR and FeatureIDE. Keep their engineering/empirical/reuse possibilities; do not rescue novelty by appending unverified missing microfeatures.
- Permission-aware search uses known native architectures and planning ideas. Different workload/selectivity is a hypothesis about usefulness, not proof of a new optimizer; competitor may adaptively route with the same information.
- Application migration becomes an empirical question about complete outcomes. Functional validation/cutover is already in the native process; source issue reports different retention requirements, not a runnable evaluation corpus.
- Research-question reframing strongly overlaps140/162/168, earlier requirements/research-revision families and known iterative agents. Draft archive/rejected directions are not newly invented here.
- Mentor concept borrows known mentoring/peer explanation/transfer principles. Exercism episode grounds mentor context access, not an observed learner-transfer failure or proof that the proposed educational sequence helps.
- Independent expected behavior, actual users/learner explanations, requirements and evaluation materials remain inputs to obtain. Existing code, author-written examples, test pass and model judges do not by themselves establish human benefit.
- No prototype, domain runtime, participants or measured advantage. Global novelty is not established. Engineering implementations, comparative materials and negative empirical results remain legitimate possible thesis contributions.

[Root-review](evidence/171-concept-review-root.json), исходные тексты: [systems](evidence/171-systems-concepts-sol.json), [data/devtools](evidence/171-data-dev-concepts-sol.json), [human/AI](evidence/171-human-ai-concepts-sol.json).

Следующий широкий шаг: Расширять набор идей через новые разнородные первоисточники и задачи, в том числе2025–2026, с заимствованием готовых методов. Сохранять несколько разных целей и видов вклада; не запускать автоматически nearest-paper/fixture цепочку последней концепции.

# Ширина через реальные запросы082

Три Sol-агента прочитали шесть разных public requests. Они подтверждают **желаемые действия пользователей/maintainers**, а не научную новизну или наличие сегодняшней незакрытой функции. Выборка удобная и ограниченная; часть свидетельств прямая, часть передана через сопровождающих.

| Задача | Фактический запрос | Что это меняет для поиска |
| --- | --- | --- |
| Постепенно внедрить анализатор | [Ruff1149](https://github.com/astral-sh/ruff/issues/1149): оставить legacy debt, не блокируя adoption | Рассматривать не только качество rule, но и внедрение в существующую команду. Count baseline и запрет новых occurrences — разные обещания |
| Пересобрать зависимый native package | [uv21296](https://github.com/astral-sh/uv/issues/21296): после изменения foo обновить связанный bar | Реальная задача для078workflow donor. Переиспользовать globs и учитывать build dependency — не одна операция |
| Передать обслуживание получателей отчёта | [Metabase33131](https://github.com/metabase/metabase/issues/33131): designated nonadmin владелец меняет recipients | Delivery maintenance и execution identity нельзя слить в одно понятие ownership; открытие issue relayed, комментарии добавляют прямые запросы |
| Организовать копию dashboard с вопросами | [Metabase42185](https://github.com/metabase/metabase/issues/42185): создавать целевую collection для копий | Задача управления связанным набором объектов, не автоматического удаления «дубликатов»; это maintainer-relayed customer quote |
| Продолжить browser-agent после ответа человека | [browser-use4798](https://github.com/browser-use/browser-use/issues/4798): внешний wait не должен поглощать active timeout и терять tool result | Нужен lifecycle совместного исполнения, а не ещё один способ генерации automation recipe. Автор отмечает nice-to-have, не urgent |
| Перенести организованную библиотеку | [Zotero3045](https://github.com/zotero/zotero/issues/3045): копировать целую библиотеку и понятно обновлять target | Add-only/replace и отсутствие history ограничивают допустимый sync. Прямой maintainer request; связанный исходный forum не читали |

Два запроса о переносе — dashboard и библиотека — имеют общий donor pattern: связанный набор объектов и явная политика переноса. Они сохранены отдельно, но не посчитаны двумя новыми научными семьями. Отдельный вопрос recipients также пересекается с прежними access/ownership направлениями; новый номер issue не делает его новой темой.

## Что уже может решаться готовыми средствами

В native документации прочитаны Ruff suppressions/selection, uv cache controls и Metabase dashboard copy semantics. Они дают реальные альтернативы, поэтому старые запросы не доказывают сегодняшнего отсутствия возможностей. Maintainer proposal, открытый статус и будущий PR не являются проверенным release.

Root дополнительно прочитал [официальный исходник LangGraph Interrupts](https://github.com/langchain-ai/docs/blob/main/src/oss/langgraph/interrupts.mdx). Checkpoint+thread/resume, interrupts в tools и привязка ответов к interrupt IDs уже документированы. При resume node выполняется заново; нужны корректные side-effect boundaries/idempotency, а после долгого ожидания — проверка внешнего контекста. Это готовый механизм для сравнения, **не проверенный drop-in fix browser-use0.12.6** и не новая идея pause/resume.

Root независимо перечитал тела browser-use4798 и Metabase42185: подтверждены формулировки, сила происхождения и отсутствие urgent claim. Комментарии root в этой проверке не перечитывал; это не новые независимые случаи.

## Конструктивное продолжение

Теперь можно исследовать несколько разных постановок на стыке реальных задач и методов078–081: внедрение анализатора в legacy codebase; перенос структурированных worksets; совместное исполнение через внешнее ожидание; обновление результатов по зависимостям. Для каждой нужен изменённый шаг/артефакт и готовый comparator. Это не выбор новой темы и не разрешение автоматически строить платформу.

Не сводить каждый вариант к «добавим policy label и checklist» и не углублять первую историю до узкого бага. Если ready workflow достаточен, reuse — полноценный результат. Все шесть постановок080 и исправления081 сохранены; данные ещё не подтверждают эффективность наших расширений.

Карточки: [developer tools](evidence/082-developer-needs.json), [analytics](evidence/082-analytics-needs.json), [human–AI/research](evidence/082-human-ai-needs.json). [Root issue check](evidence/082-primary-check-root.json), [native wait method](evidence/082-native-wait-root.json), [JSON-карта](observed-needs-082.json).

Никаких runtime, прототипов, новых test fixtures, приватных коллекций, сообщений третьим лицам или изменений основного проекта в этом проходе нет.

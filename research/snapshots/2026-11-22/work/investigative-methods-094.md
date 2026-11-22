# Разные вычислительные и исследовательские методы — 094

Расширение [общей карты087](thesis-landscape-087.md) после [конфигурационных комбинаций093](cross-method-seeds-093.md). Все три метода известны; для нас это новые прочитанные опоры, а не три заявленные научные новизны.

| Задача | Источник | Механизм | Наш возможный перенос | Существенная граница |
|---|---|---|---|---|
| **Диагностика ошибочного вычисления** | EXQUISITE,2017 | Ожидаемые и верные значения → constraint model → наборы подозрительных формул; уточняющие вопросы и fragment tests. | Для ограниченного analytical fragment использовать partial tests, чтобы выбрать следующее наблюдение. | Кандидаты согласованы с моделью, но это не подтверждённая причина. Прочитан2-page tool paper, не encoding/optimality proof или первичные материалы цитируемых исследований. |
| **Задание аналитического SQL** | Sickle,PLDI2022 | Пользователь показывает часть вычисления ячейки; synthesis использует provenance consistency и abstract-provenance pruning. | Связать demonstration и кандидаты SQL с редактором/просмотром вычислений. | User study изолирует specification creation, скрывая disambiguation и query understanding. Согласованный пример не устанавливает единственный или правильный для всей задачи SQL. |
| **Поиск релевантных таблиц** | Thetis,EDBT2025 | Entity tuples → mapping к разным колонкам → KG type/embedding similarities → table ranking, с LSH prefilter. | Из выбранных разрешённых объектов результата искать дополнительные источники и уточнять mapping. | Semantic relevance не означает joinability, правильную population или business metric. Wikipedia benchmark proxy и GitTables scalability нельзя подменять измеренной пользой аналитика. |

## Источники и готовое покрытие

[EXQUISITE2017](https://web-ainf.aau.at/pub/jannach/files/Conference_VLHCC_2017.pdf) описывает tool workflow и названный diagnosis backend. Отдельная найденная статья2025 не прочитана в полном тексте и не используется как доказательство алгоритма. Современная доступность add-in неизвестна.

[Sickle,PLDI2022](https://arxiv.org/html/2204.07102v1) уже реализует computation-demonstration specification и provenance-guided search. В сильном baseline допускается этот же метод с теми же примерами и ручным разрешением неоднозначностей; новая оболочка не становится новым synthesis algorithm.

[Thetis,EDBT2025](https://www.openproceedings.org/2025/conf/edbt/paper-108.pdf) уже задаёт entity-tuple semantic table search. Возможный result→search adapter сравнивается с прямым Thetis/BM25 и теми же KG links. Репозиторий лишь указан в статье; здесь не устанавливался и не аудировался.

Для всех: исходный метод, авторское применение к SQL-инструменту и измеренная польза различаются. Дополнительные данные/модели/ожидания должны быть явно получены. Нет готового датасета сегодня — не причина исключать тему; пригодны и независимо заданные controlled tasks.

Карточки: [диагностика](evidence/094-diagnosis-method-breadth.json), [демонстрация](evidence/094-demonstration-method-breadth.json), [поиск](evidence/094-discovery-method-breadth.json), [root checks](evidence/094-primary-checks-root.json), [общий JSON](investigative-methods-094.json). Методы не запускались; собственных участников и effect estimates нет.

Следующий проход проверит разные реальные задачи пользователей, включая ещё одну раннюю семью вне этих методов. Точное соответствие методу не предполагается заранее.

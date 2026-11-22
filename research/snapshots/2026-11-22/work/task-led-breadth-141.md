# Три другие задачи: идентификаторы, DNS и невизуальное авторство

Поиск снова расширен к разным работам пользователя. Источники — конкретные публичные обсуждения, а не наши выдуманные запросы; новые детали не означают новую научную семью или текущую missing feature.

| Задача | Источник | Готовый полный процесс | Важное отличие |
|---|---|---|---|
| Получить target authority links по внешним IDs без имён | [OpenRefine6044](https://github.com/OpenRefine/OpenRefine/issues/6044) | [Iterative reconciliation](https://openrefine.org/docs/manual/reconciling) с правильным namespace/property, review и извлечением IDs | Присвоить уже известный targetID — не найти его по foreignID |
| Перенести записи из parent DNSzone в subzone черезCI | [octoDNS168](https://github.com/octodns/octodns/issues/168) | [Configuration/noop/review/deploy/verify](https://octodns.readthedocs.io/en/latest/getting-started.html), [zone configuration](https://octodns.readthedocs.io/en/latest/configuration.html) | Валидная финальная конфигурация не доказывает приемлемый переход |
| Самостоятельно изменить notebook соscreenreader | [JupyterLab15303](https://github.com/jupyterlab/jupyterlab/issues/15303) | [VSCodeaccessibility](https://code.visualstudio.com/docs/configure/accessibility/accessibility) + [notebook authoring](https://code.visualstudio.com/docs/datascience/jupyter-notebooks) и настройкаAT | Чтение готового документа не создание/перестройка/сохранение |

У data-задачи sourceexample содержит GeonamesIDs и желаемые WikidataQIDs как тип результата, но правильные пары нами не получены. Manual прямо говорит, что Usevaluesasidentifiers не делает lookup. Currentname-free mapping остаётся UNKNOWN, а не доказанным отсутствием функции.

DNSissue закрыт с конкретным maintainer-reported NS1примером: parentzone lenient позволяет sync. Это существенное nativecoverage. При этом maintainer оспаривал универсальную безопасность предложенного порядка, ссылаясь наprovider behavior. RFCизкомментария и implementation не аудированы, запросовDNS/измененийнет.

Notebookобсуждение содержит firsthanddeveloper/tester опыт сNarrator/Orca, включая исправление раннего совета оmode. Это не BLVuserstudy и не проверка текущей версии2026. Nativealternative документирован, но реальная связкаeditor/AT/OS/kernel и самостоятельное выполнение не проверены.

Возможные ВКР остаются разными: подготовка корректных authoritylinks, конструирование и оценка стадийного сетевого изменения, исследование полного nonvisualauthoring. Для каждого допустим native reuse или инженерное/эмпирическое сравнение. Ни одна тема не выбрана и новая методика не установлена. [Полные карточки](task-led-breadth-141.json), [rootсверка](evidence/141-task-fit-root.json), [независимое чтение](evidence/141-primary-reading-root.json).

В141нет runtime,authoritylookup,DNStraffic,редактирования notebook,participants илиmainproject changes. [Полная карта138](thesis-landscape-138.md), [методы139](primary-method-breadth-139.md) и [варианты140](cross-domain-operations-140.md) сохранены. Далее — разные методы для этих широких классов задач и проверка границ переноса, без углубления одного issue в toycase.

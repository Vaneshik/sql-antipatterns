# Публичные затруднения и готовые пути

Шесть конкретных пользовательских сообщений, три открытых и три закрытых на дату чтения. Ни статус, ни одиночная жалоба не доказывают современный дефект, масштаб спроса или самостоятельную тему ВКР.

| Инструмент | Что установлено | Роль в поиске темы |
| --- | --- | --- |
| [dbt](https://github.com/dbt-labs/dbt-adapters/issues/373) | Historical reporteddefect with mergedfix; firstfixedrelease/adaptercoverage unestablished. | Штатное ограниченное сохранение результатов, не установлен самостоятельный thesisgap. |
| [Metabase](https://github.com/metabase/metabase/issues/12666) | Historicalduplicate; currentv65doc explicitlysupports aliasmapping. | Исправление SQL+metadata — готовый путь; отдельный aliaschecker не обоснован. |
| [Temporal Python SDK](https://github.com/temporalio/sdk-python/issues/1976) | Closednotplanned, laterauthorreports newruns fixedbut oldhistories unreplayable; causalityunconfirmed. | Паспорт/ручнаясверка полезны как workflowчасть; новый recoveryengine не обоснован. |
| [LangGraph](https://github.com/langchain-ai/langgraph/issues/9075) | OpenFunctionalAPIreport; officialStateGraphIDmap isalternative, notproof FunctionalAPI fixed. | Очередь/экспорт интерфейса возможны; новый scheduler не требуется. |
| [OpenTelemetry](https://github.com/open-telemetry/opentelemetry-collector/issues/11969) | Authoracknowledged scopedmisunderstanding; currentopenstatus notimplementationbug. | Collectorconfiguration/empiricalresourcepassport ratherthan newlimiter. |
| [Semgrep](https://github.com/semgrep/semgrep/issues/3388) | Historicalclaimedfix0.77 pluslater0.90counterreport; currentruntimeunverified. | Native .fixed/--test готов; возможен domainrule/corpus, не новый autofixengine. |

## Практический вывод

Самые мелкие варианты — контроль LIMIT, alias mapping, небольшая очередь ответов или упаковка одного rule — пока имеют слабое основание для самостоятельной ВКР. Они остаются материалом и готовыми примерами для более крупной инженерной или эмпирической работы. Это не исключает исходные широкие цели и не выбирает победителя.

[dbt fix #376](https://github.com/dbt-labs/dbt-adapters/pull/376) уже merged; [Metabase v65](https://www.metabase.com/docs/latest/questions/native-editor/field-filters) документирует alias mapping; [LangGraph StateGraph](https://docs.langchain.com/oss/python/langgraph/interrupts#handling-multiple-interrupts) даёт ID map для параллельных вопросов. Это разные уровни свидетельств: исправление кода, текущая инструкция и альтернативный API; не доказательство исправления любой старой установки.

Для Temporal новые исполнения и старые истории рассматриваются отдельно. Для Collector общий scope памяти уже разъяснён автору. Для Semgrep поздний исторический контрпример сохранён, актуальный engine не проверен. Собственных запусков и измерений пользы нет.

[Полные карточки](public-problem-signals-207.json), [разбор](evidence/207-review-root.json), [проверка root](evidence/207-source-check-root.json), [общая карта](thesis-landscape-200.md). Далее — шесть полных постановок ВКР с пригодным результатом и сильной готовой базой, не разрастание маленьких проверок.

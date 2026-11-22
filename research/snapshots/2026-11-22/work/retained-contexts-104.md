# Другие ранние контексты — 104

Три разные задачи: завершить работу после ответа, интерпретировать audit и переназначить ссылки на поля. Это ротация сохранённых контекстов, не новые семейства или shortlist. В каждом случае готовый полный процесс — сильный baseline; авторские адаптации не исполнены.

| Завершённая задача | Первичное свидетельство | Готовый процесс / возможный артефакт | Граница |
| --- | --- | --- | --- |
| Ответить на запрос review и завершить выбранную tool operation либо отменить её | [n8n37692:firsthand report2.38.2, fullbody+3returnedcomments vsmetadata4; reported404/open state not verified currentgap.](https://github.com/n8n-io/n8n/issues/37692) | Native n8n review request→approve/deny→tool execution/rejection handling; name/parameters available. При необходимости обычные app validation/postcondition tasks дают разрешённый outcome/error. Это не новый pause/resume protocol. | Demo Create record лишь возвращает строку; persistent commit не продемонстрирован. Approval metadata не доказывают authority/payload immutability/exactlyonce. [Scope](evidence/104-wait-resume-sol.json) |
| Получить проверяемую связь события с credential/session и доверенно выданной account/application identity | [AWS official2021 scenario+current guide, не observed customerincident/ownstudy.](https://aws.amazon.com/blogs/security/how-to-relate-iam-role-activity-to-corporate-identity/) | Native assumed-role sourceIdentity propagation+CloudTrail event/session/issuer review; explicit configured issuance matters. Scoped native correlation query/export и квалифицированный account/application result; missing link остаётся unresolved. | AWS не контролирует supplied value; service/service-linked on-behalf exception. String/record не proof of human, historical entitlement or intent. Instrumentation не retroactive recovery. [Scope](evidence/104-audit-interpretation-sol.json) |
| Массово переназначить owner-selected field references в сохранённых questions после source/schema change | [Metabase35943:body+2comments, Redshift rename/BigQuery similar and relayed deployment. Old/open/request not currentabsence.](https://github.com/metabase/metabase/issues/35943) | Native Pro/Enterprise serialization export→edit qualified source refs→import; all-source same-schema connection swap can suffice. Edited native-importable migration package с сохранёнными question IDs, unresolvedrefs и independently supplied checks. Спецификация, не созданный пакет. | v65guide не sameinstalledrelease как oldissue. Same-version export/import required;v60format changed. Field correspondence не businessmeaning preservation; arbitrarySQLrefs не автоматически rewritable. [Scope](evidence/104-field-identity-sol.json) |

## Что не смешивать

**Wait/resume.** Human/external wait — отдельный сохранённый контекст; исходная DB-wait investigation не переименована. Возобновление control flow, корректный tool input, полезный outcome и внешний commit — разные факты. В source demo нет persistent record creation. Native n8n/готовый durable workflow с ordinary application checks может полностью покрыть задачу.

**Audit.** Trusted issuance и документированный session linkage позволяют ограниченную account/application attribution. Source identity не даёт автоматически физического человека, полномочия или причину действия. Отсутствующее поле нельзя восстановить будущей настройкой. AWS source — developer scenario/docs, не независимый investigation benchmark.

**Field identity.** Owner задаёт fully scoped old→new mapping; одинаковое имя не mapping oracle. Metabase item EntityID, внутренний field ID, serialized source name и storage field ID различаются. Native serialization — уже маршрут переноса, не просто export. Версии/формат должны быть совместимы; чтениеv65не доказывает migration старого instance. Бизнес-смысл проверяется отдельно от правильной ссылки.

## Готовое покрытие и возможная оценка

- **W104-APPROVAL-TO-OUTCOME**: Полный правильно настроенный native gated-tool workflow с теми же policy/postconditions уже выражает операцию. Substantial workflow/agent integration reframe.
- **A104-QUALIFIED-AUDIT-ATTRIBUTION**: Native CloudTrail filters/session views и эксперт с теми же trusted mappings уже могут завершить задачу. Large audit/application integration или standalone.
- **F104-SAVED-CONTENT-REBINDING**: Version-compatible native export/edit/import+expert scripts с теми же scoped mappings/tests уже могут выполнить перенос. Adjacent/standalone content migration tooling.

Root независимо прочитал [AWS boundaries](evidence/104-audit-boundary-root.json) и [serialization/version requirements](evidence/104-serialization-root-check.json). Сверка [GitHub source head](evidence/104-source-head-root.json) показала совпадение default-branch commit с локальным `7924e9dbd3fd9c8572492f7208144d6aec8e822d`; это metadata/source basis, не live UI validation.

В будущем сравнение получает одинаковые policies, raw evidence, mappings, expected outcomes и право эксперта настроить те же native checks. Учитываются настройка и поддержка, а не только последний клик. Controlled independently specified tasks допустимы; benefit наших адаптаций не измерен. Никаких Slack messages, private logs, imports, runtime или project edits здесь не было.

Дальше — общая сверка [карты097](thesis-landscape-097.md) с098–104: новые задачи, ready coverage, авторские артефакты и исходные альтернативы в одном читаемом сравнении. Последняя тройка не становится выбранной реализацией.

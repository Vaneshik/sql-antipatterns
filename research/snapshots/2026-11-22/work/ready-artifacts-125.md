# Реальные артефакты трёх методов

| Метод | Что установлено | Что остаётся неизвестным |
|---|---|---|
| RESULTDB | Авторская страница ведёт к pinned mutable-ResultDB; прочитаны README и experiment instructions, включая rewrites и postjoin | Build/runtime, общий JDBC/wire interface, корректность целевогоconsumer и реальный end-to-end transfer |
| TouchScribe | Найден pinned labrepo, README и rootMITlicense. README явно говорит incomplete/notready; нужны внешние model/TTS/Firebase inputs | Exactstudyrevision, полный набор моделей/данных, workingcamera→speech setup. ТекущийCodex не предполагается отдельнымproviderAPI |
| MARTE | Получен versioned Zenodoархив2005253байт,checksumсовпал. Есть invocationconfig и JSONзапись370instructions | Совместимый controller/testbed, смысл и полнота payloads, результаты replay. Связанный историческийposrepo не подтверждает текущийMARTEbackend |

[Полные экраны](ready-artifacts-125.json) сохраняют версии и scope чтения. [Root review](evidence/125-artifact-review-root.json) отделяет наличие source/resultartifact от работающей установки. [Независимое TouchScribeREADME чтение](evidence/125-touchscribe-root.json), [прямое исследование MARTEархива](evidence/125-marte-archive-root.json).

## Сохранённый материал MARTE

[Локальный ZIP](corpus/125-marte/original_experiment.zip), [manifest/hash/inventory](corpus/125-marte/manifest.json), [прочитанная конфигурация и структура записи](corpus/125-marte/selected-structure.json). Архив содержит3012entries, включая directories; он не извлекался. Прочитаны114байт invocationconfig и структура154150байтJSONrecording, не все scripts/outputs/metadata. Ничего из архива не исполнялось.

Это результат авторского эксперимента, а не подтверждённый runnablecontroller или наш воспроизведённый benchmark. Metadata licensing statements, rootlicenses и dependencyrights имеют разные scopes; полного licenseaudit нет.

[Методы124](primary-operations-124.md) и [полная карта121](thesis-landscape-121.md) остаются опорами. Следующий проход — конкретные варианты переноса с учётом реально установленных inputs и ограничений. Native reuse и nontransfer допустимы; scientificnovelty/польза не установлены.

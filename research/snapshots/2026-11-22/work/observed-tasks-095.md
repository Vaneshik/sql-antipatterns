# Реальные задачи и границы соответствия методам — 095

Три прочитанных публичных запроса после [методов094](investigative-methods-094.md). Задача пользователя сохраняется даже тогда, когда найденный нами метод ей не соответствует.

| Задача | Источник | Нужное действие | Происхождение | Соответствие методу / сильная простая альтернатива |
|---|---|---|---|---|
| **Аудит итога pivot** | Metabase75105,2026 | Перейти от total cell к составляющим исходным строкам. | Автор описывает friction и передаёт потребность business users; отдельного end-user наблюдения нет. | PARTIAL: дополнительное наблюдение полезно, но нет неверного итога/expected values/component model для EXQUISITE. **Baseline:** Настроенный details/drill-through или подробный query с тем же scope. |
| **Выбор поля для фильтра** | Metabase25175,2022 | Увидеть существующие описания, различить похожие поля и выбрать нужный relation path. | Прямой пользовательский запрос; прочитаны body и2comments. | MISFIT для Sickle: выбор поля/пути не равен демонстрации вычисления. Простой metadata UI может покрыть задачу. **Baseline:** Native picker+те же descriptions/schema navigation. |
| **Невизуальная работа с notebook** | JupyterLab6404,2019 | Перемещаться между cell input/output/actions и ориентироваться в документе screenreader-ом. | Contributor design discussion плюс прямой commenter interest/testing offer. | OUTSIDE094: сохранённая accessibility-линия, не запрос generated summary или semantic chart interpretation. **Baseline:** Доступный document-centric Notebook+keyboard/AT workflow, реально проверенный в выбранном окружении. |

## Что действительно установлено

[Pivot75105](https://github.com/metabase/metabase/issues/75105) — запрос на просмотр исходных записей агрегата. Из него не следует, что total неверен, пользователи знают expected value или хотят diagnosis engine. Root независимо прочитал body; комментариев нет.

[Field picker25175](https://github.com/metabase/metabase/issues/25175) — прямой запрос на descriptions при выборе поля. Два комментария не устанавливают выпущенное исправление. Наличие рабочего native modal — часть baseline, а не отсутствие authoring system.

[Notebook6404](https://github.com/jupyterlab/jupyterlab/issues/6404) — исторический запрос на навигацию для screenreader. [Официальная accessibility statement](https://jupyterlab.readthedocs.io/en/latest/getting_started/accessibility.html) рекомендует более простой Notebook workflow, но дата самого statement2024 важна; это не выполненная нами проверка современного AT.

Ни один open status не доказывает актуального пробела. Три threads не показывают распространённость проблемы, эффект интерфейса или готовность учебного benchmark. При последующей оценке controlled tasks с независимыми требованиями допустимы.

Карточки: [исследование итога](evidence/095-diagnosis-task-anchor.json), [поиск поля](evidence/095-data-discovery-task-anchor.json), [невизуальная навигация](evidence/095-retained-task-anchor.json), [root review](evidence/095-task-fit-review-root.json), [общий JSON](observed-tasks-095.json). GitHub default head проекта отдельно [проверен](evidence/095-source-head-root.json) и совпадает с локальным срезом.

Следующий проход вернётся к другим исходным направлениям: DB-test triage, достаточность приближённого результата и перенос аналитического контекста. Три последних запроса не превращаются в обязательные прототипы.

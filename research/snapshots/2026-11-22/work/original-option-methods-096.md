# Три исходных направления и другие механизмы — 096

Ротация исходных `THESIS-DB-TEST-TRIAGE`, `PARTIAL-RESULT-SUFFICIENCY`, `CONTEXT-TRANSFER`; [общая карта087](thesis-landscape-087.md) остаётся шире этих трёх.

| Исходная задача | Источник | Что делает метод | Граница переноса | Сильная готовая опора |
|---|---|---|---|---|
| **DB-test triage / соседнее recovery testing** | Sieve,OSDI2022 | Из опорных событий получить допустимые perturbation plans и сравнить состояние/эффекты после вмешательства. | Только при явном interruption/recovery contract. Это соседний механизм тестирования, не подтверждённая причина произвольного flaky DB-test. | Готовый event-triggered fault runner с теми же точками, состоянием, masks и требованиями. |
| **Работа с неполным ответом** | Coupling Guidance and Progressiveness,CGF2025 | По мере появления результатов менять направление вычисления и степень помощи; различать local/global progress. | Conceptual model и case analyses, не новый controlled benefit study. Локальная зрелость/visual stability не статистическая точность. | Готовая steerable progressive visualization с теми же partial states и manual region selection. |
| **Перенос контекста между видами и кодом** | B2,UIST2020 | Shared queryAST/lineage превращает brushing в base filter, пересчитывает target grouping и отдаёт selected data/query code. | Поддержанный lineage fragment, не arbitrary SQL/UDF или связывание одноимённых колонок. Study не рандомизированное сравнение с native workflow. | Прямой B2/BI selection-to-code или ручной query с теми же mapping и lineage. |

## Что подтверждено источниками

[Sieve,OSDI2022](https://www.usenix.org/system/files/osdi22-sun.pdf): reference-based perturbations и differential state checks для controllers. Root сверил выбранные методы oracle и ограничения. Нормализация недетерминизма может скрывать дефекты; вмешательство не доказывает причину.

[Progressive guidance,CGF2025](https://onlinelibrary.wiley.com/doi/full/10.1111/cgf.70115): модель user/computation/guidance и case analyses. DoRIAH+ — предложенный redesign; не выдаётся за реализованную новую user study.

[B2,UIST2020](https://vis.csail.mit.edu/pubs/b2.pdf): selection-to-data/code через общую query representation. Семь first-use участников — ограниченный source study, не доказательство нашего SQL-transfer gain.

Текущая карточка DB-triage больше не требует только production incidents. Controlled задачи с заранее независимо заданными причиной/альтернативами и oracle допустимы; прежние поля сохранены в истории. Проверка переноса на реальные задачи — отдельный слой. [Исправление](evidence/096-evaluation-gate-correction-root.json).

Подробности: [DB-тесты](evidence/096-db-test-method-breadth.json), [неполный ответ](evidence/096-partial-answer-method-breadth.json), [контекст](evidence/096-context-transfer-method-breadth.json), [root review](evidence/096-rotation-review-root.json), [общий JSON](original-option-methods-096.json). Установок, runtime и собственных участников не было.

Следующий шаг — обновить общую карту с этими и другими088–095находками, а не автоматически углублять последние три метода.

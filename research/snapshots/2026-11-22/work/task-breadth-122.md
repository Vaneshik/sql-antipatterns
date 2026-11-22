# Три задачи из публичных материалов

| Законченная работа | Источник задачи | Готовая основа и границы |
|---|---|---|
| Передать выгрузку без незаметно потерянных столбцов | [Metabase59497](https://github.com/metabase/metabase/issues/59497), report2025: ARRAY column, позднее уточнён static embedding | [Native export](https://www.metabase.com/docs/latest/questions/exporting-results), чтение файла и обычный workaround могут быть достаточны. Это не запрос анонимизации; причина/универсальный fix не установлены |
| Самостоятельно связать категории и значения диаграммы без зрения | [Mermaid5632](https://github.com/mermaid-js/mermaid/issues/5632), developer report2024 о порядке VoiceOver | [Highcharts accessibility](https://www.highcharts.com/docs/accessibility/accessibility-module) — сильная готовая основа для числовых charts. Не проверены arbitrary graph coverage, текущий Mermaid и реальные участники |
| Продолжить совместную вычислительную публикацию на разных машинах | [Quarto3599](https://github.com/quarto-dev/quarto-cli/issues/3599), исторический закрытый report2022 | [Quarto execution/freeze](https://quarto.org/docs/projects/code-execution.html) различает render saved results и reexecution. Старый hash-case не доказательство нынешнего пробела; render не гарантирует обновление внешних данных |

Это три разных результата, не три новых семейства или доказанные потребности в наших инструментах. Технические reports и документация не заменяют собственное исследование пользователей. Готовый полный workflow с экспертом может решить задачу целиком.

[Подробные карточки](task-breadth-122.json) сохраняют прочитанные body/comments/docs и статус каждого источника. [Root fit review](evidence/122-task-fit-root.json) отделяет запрос от авторской гипотезы; [независимое чтение Mermaid](evidence/122-mermaid-task-root.json) фиксирует внутреннюю несогласованность численного примера без диагноза implementation.

Для будущей оценки допустимы независимо заданные авторские данные, вопросы и expected results. Проверять нужно целостность выгрузки, самостоятельный содержательный ответ и нужное состояние вычислительной публикации соответственно. Формат файла, валидный HTML, совпавший hash и exitstatus не взаимозаменяемые критерии. Установок, runtime, новых fixtures или участников здесь нет.

[Полная карта121](thesis-landscape-121.md) остаётся открытой. Следующий проход — разные авторские преобразования этих workflows с явным изменением действия/артефакта либо честным выводом о достаточности готового решения.

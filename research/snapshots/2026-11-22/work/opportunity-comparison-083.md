# Четыре разных результата из реальных задач и готовых методов

Это конструктивный синтез082 и методов078–081. Четыре направления не ранжированы. Для каждого указан конкретный результат работы; ни одно не стало автоматически выбранной темой или заданием на реализацию.

| Возможность | Изменённая операция и результат | Что уже существует / текущий вывод |
| --- | --- | --- |
| **Поэтапное внедрение SQL-анализатора** | Применять выбранное правило допуска legacy findings к последующим изменениям и получать проверяемый admission/gate result | Baselines, suppressions и new-code gates уже готовы. Возможен SQL adapter с разделением долга и неподдержанного анализа; это не новый ratchet algorithm |
| **Пересчёт по зависимостям** | Вычислять ключи у владельца входов, передавать downstream dependency value и собирать native rebuild DAG | Dependency propagation и scheduling известны. Owner-root representation может быть интеграцией; готовый build/workflow runner может покрыть всё |
| **Перенос связанного набора объектов** | Получить согласованный набор add/shared/copy/scoped-replace операций и отображение новых identities/references | Graph copy, manifests и sync известны. Исследуемая гипотеза — поддержать смешанные отношения там, где native operation по отдельности требует ручной координации |
| **Продолжение работы агента после ожидания** | Вынести external wait на durable boundary с определённым resume/cancel и корректным повторным входом | **Ready reuse**: LangGraph/durable workflow уже даёт механизм. Не установлен отдельный новый метод; возможен только конкретный integration contract/adapter |

## Самая прямая связь с текущей ВКР

Gradual adoption опирается на реальный запрос Ruff1149 и structured findings текущего Analyzer. Но переход к CI/admission требует inventory SQL units, schema/context и стабильных проектных mappings; DBeaver editor preview сам по себе этого не даёт. Count policy, changed-code scope и grandfathered occurrences — разные обещания, их нельзя молча подменять.

Root проверил [официальную страницу SonarQube](https://docs.sonarsource.com/sonarqube-server/user-guide/about-new-code), отображающую Server2026.5. Rule profiles, quality gates и варианты определения new code уже документированы. Поэтому «дать выбрать границу» само по себе не новое решение. Возможный вклад — конкретная SQL integration или результат сравнения workflow, а не новый механизм gradual adoption.

## Где есть пространство для конструктивного переноса

Для связанного workset автор может захотеть одни объекты оставить общими, другие скопировать независимо, а отдельный target заменить. Предложение — преобразовать эти явно заданные отношения в один coherent native-operation bundle, включая rewiring ссылок и исключения. Это уже изменяет операцию, а не просто добавляет подпись к policy. Но native copy/move плюс та же информация и ручной checklist могут оказаться достаточными.

Из Metabase и Zotero не следует, что можно угадывать identity по названию, историю удалений, желаемую бизнес-семантику или безопасность замены. При пустом destination и обычной независимой копии лучше просто использовать native transfer. Большой вариант этой темы был бы перепостановкой ВКР, не небольшой функцией RelNode-анализатора.

Отдельно сохранена задача **обслуживания получателей подписки**. Она касается delivery permissions и creator execution identity. Ни корректный transfer bundle, ни wait token не дают права менять recipients или переносить привилегии. Мы не собираем все случаи в универсальный ownership framework.

## Продолжение без сужения до микродеталей

Далее — свежие методы из трёх разных областей: представление/обучение изменений программ и diagnostics; incremental computation; интерактивный переход от намерения к исполнимой трансформации. Для каждого — прочитать существенный метод, указать механизм и реальный возможный перенос, сверив уже известные работы. Это расширяет методическую основу вместо очередного погружения в одну fixture.

Карточки: [adoption/recomputation](evidence/083-adoption-recomputation-opportunities.json), [structured transfer](evidence/083-structured-transfer-opportunity.json), [human wait](evidence/083-human-wait-opportunity.json), [root native adoption check](evidence/083-native-adoption-root.json). [JSON-синтез](opportunity-comparison-083.json), [шесть исходных запросов](observed-needs-082.md).

Все шесть task anchors082 сохранены. Прямой запрос, наша гипотеза, корректность и измеренная польза различаются. Новизна/эффективность не установлены; runtime, прототипов, user study и изменений основного проекта нет.

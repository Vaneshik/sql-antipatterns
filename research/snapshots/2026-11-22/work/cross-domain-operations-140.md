# Три разные комбинации методов

Это авторские варианты законченных операций, а не найденные новые жалобы пользователей или доказанные новые методы. Проверены ближайшие готовые процессы.

| Вариант | Вход → действие → законченный результат | Готовая основа |
|---|---|---|
| Создать ограниченное расширение приложения | Семантика языка и host API → поэтапное авторство/проверка → исполняемый guest, узкий adapter и native config/tests | Hazel/Truffle плюс [GraalVM](https://www.graalvm.org/latest/security-guide/sandboxing/) или [Extism manifest](https://extism.org/docs/concepts/manifest/) |
| Подготовить investigation plan | Карта темы/альтернативы и доступные материалы → выбор различающих действий → план, который другой исследователь может начать выполнять | [Co-STORM](https://aclanthology.org/2024.emnlp-main.554.pdf), [AI co-scientist v1](https://arxiv.org/html/2502.18864v1) и исследователь с полными tools |
| Обновить защищённый backend | Старый image/profile и требования → update/review/profile lifecycle/regression → согласованный image+profile+deployment/tests | [SPO profiles](https://github.com/kubernetes-sigs/security-profiles-operator/blob/main/doc/profiles.md), [recording](https://github.com/kubernetes-sigs/security-profiles-operator/blob/main/doc/recording.md), [Docker Scout](https://docs.docker.com/scout/quickstart/) |

В первом варианте язык меняет authoring, а native runtime задаёт execution boundary. Нельзя предположить автоматическую совместимость нового DSL с sandbox или готовый Hazel exporter. Pure partial evaluation не оправдывает необратимые effects; host API сам остаётся частью защиты.

Второй вариант отличается от обзора/карты выбранными действиями и критериями интерпретации. Но core уже существенно покрыт существующими research systems: новая generic формула «из идей в план» не установлена. План не выполненное исследование, ranking не истина.

Третий вариант сопровождает несколько согласованных артефактов после изменения приложения. Native SPO уже имеет lifecycle/application machinery; новый versioned profile сам по себе не новизна. Recording не разрешение на доступ, а greener CVE report не функциональная корректность или security proof.

[Полные карточки](cross-domain-operations-140.json) содержат независимые outcomes, whole same-info expert baselines, полные затраты и условия отказа от предложенной интеграции. [Root-сверка](evidence/140-operation-review-root.json), [независимое чтение](evidence/140-primary-reading-root.json). Engineering/empirical/reuse возможны без нового алгоритма; польза дополнительного инструмента не установлена.

Содержательно прочитано7новых primaryURLs. Отдельная Extism quickstart category — navigation, не полноценный build tutorial; неудачный URL не означает отсутствие продукта. В140нет установки, модели/endpoint calls, rollout, fuzzing, exploit traffic, участников или изменений основного проекта.

[Шесть методов139](primary-method-breadth-139.md) и [полная карта138](thesis-landscape-138.md) сохранены. Эти три варианта не выбирают тему и не закрывают исходные19целей. Далее поиск снова расширяется к задачам данных, сетевых операций и доступного авторства, с проверкой повторов прежней карты.

# Готовые процессы для шести задач — 091

Продолжение [сравнения090](thesis-contributions-090.md). Проверяется целая задача с сильным готовым процессом и экспертной настройкой, а не отсутствие отдельной кнопки. Выбранной темы и рейтинга нет.

| Задача | Что уже готово | Интеграция или непроверенная область | Как меняется заявка на вклад |
|---|---|---|---|
| **Исследовать SQL-результат** | DBeaver сохраняет/повторяет фильтры и историю; UpSet/notebook составляет области пересечений. | Возможен adapter query/result/identity; snapshot, полные counts и transport predicates этой документацией не установлены. Не объявлять их отсутствующими. | Новый селектор или история фильтров не обоснованы. Проверять интеграцию против настроенного native workflow. |
| **Проверять изменения анализатора** | Rule assertions, typed snapshots, selective updates и custom helpers уже образуют полный процесс. | SQL-specific fixture/serializer с наблюдаемыми статусами; точный существующий project test adapter не аудирован. | Инженерный adapter или оценка maintenance effort. Не новый regression algorithm. |
| **Строить RAW/COMPARABLE сравнение** | Готовые paired queries/filters/mappings плюс два явно сохранённых комплекта SQL/config/results. | Общее authoring представление возможно; native UI cloning/history не проверены API excerpt. | Не новый cohort method. Сравнивать с двумя native comparisons и обычными versioned файлами. |
| **Выпускать разметку и следующий batch** | Label Studio filters/tabs/order/import-export плюс CrowdTruth scoring уже дают значительную часть процесса. | Нужен явный task/rater/answer mapping. Raw export schema и instruction history не проверены; edition limits учитывать. | Не новый batching/uncertainty method. Сравнивать с platform+CrowdTruth+versioned exports. |
| **Планировать последовательные опыты** | Ax хранит experiment/trials/data и ask/tell; BoTorch даёт cost-aware method. | Предметный evaluator/cost adapter. Совместимость выбранной cost-aware стратегии и Ax не исполнена; docs не доказывают cost-aware default. | Новый planner по одному журналу не нужен. Проверять полную стоимость adapter против прямого Ax/BoTorch. |
| **Выяснять незаданные потребности** | KJ facilitator workflow уже включает inquiry, affinity, потребности и разные перспективы. | Evidence-linked aid можно сделать на обычной доске/таблице; преимущество нового workspace не показано. | Методика/эмпирическая работа возможны; новый discovery algorithm или полнота stakeholders не установлены. |

Возможная инженерная ВКР остаётся допустимой: использовать готовый метод и проверить предметную интеграцию. Эмпирический результат требует самостоятельной оценки. Документация не доказывает пользовательскую пользу; неизвестная возможность продукта не считается отсутствующей. Если настроенный готовый процесс даёт тот же результат дешевле, результат исследования — его заимствование.

## Что проверено

Три новые первичные страницы: [DBeaver filters](https://dbeaver.com/docs/dbeaver/Data-Filters/), [Label Studio Data Manager](https://labelstud.io/guide/manage_data), [Ax Experiment](https://ax.dev/docs/experiment/). Root независимо прочитал ту же страницу DBeaver; это одно чтение источника по смыслу библиографии. Остальные источники переиспользованы с прежними датами и границами. Возможности конкретных установленных версий не запускались.

[Около проекта](evidence/091-current-project-ready-workflows.json), [аналитические задачи](evidence/091-analytics-ready-workflows.json), [самостоятельные задачи](evidence/091-standalone-ready-workflows.json), [root review](evidence/091-whole-workflow-review-root.json), [общий JSON](ready-workflows-091.json).

## Следующий широкий проход

Вернуть в активное сравнение обучение самостоятельному чтению SQL, приватное воспроизведение сбоев и выяснение назначения незнакомого SQL. Они сохранены в [общей карте087](thesis-landscape-087.md), но не вошли в шесть примеров090. Это ротация охвата, а не новый shortlist. Не назначены узкий SQL-эксперимент или прототип.

# Ещё шесть разных системных задач

Продолжение поиска вширь: три Sol-агента сменили области. Это разные цели работы в известных областях, а не шесть заявленных новых научных семейств.

| Задача | Заимствуемый подход | Что нужно получить |
|---|---|---|
| Устранить последствия нежелательного действия, сохранив последующую полезную работу | [RETRO, OSDI2010](https://www.usenix.org/legacy/events/osdi10/tech/full_papers/Kim.pdf) selective re-execution | Восстановленное состояние с сохранённой легитимной работой |
| Восстановить потерянные результаты вычислений | [Ray, OSDI2018](https://www.usenix.org/system/files/osdi18-moritz.pdf), [current fault-tolerance docs](https://docs.ray.io/en/latest/ray-core/fault_tolerance/objects.html) | Завершённое вычисление с учётом ограничений повторного выполнения |
| Выбрать изменение, ускоряющее приложение | [Coz, SOSP2015](https://sigops.org/s/conferences/sosp/2015/current/2015-Monterey/090-curtsinger-online.pdf) causal profiling | Реальный полезный patch, а не только hot spot |
| Вовремя вызвать нужное действие дежурного | [SRE multiwindow burn-rate workflow](https://sre.google/workbook/alerting-on-slos/) | Настроенные page/ticket rules с понятными trade-offs |
| Выполнить отложенные задачи с учётом энергосети | [CarbonFlex v1,2025](https://arxiv.org/html/2505.18357v1) coordinated provisioning/scheduling | Завершённые jobs в допустимый срок с учётом полной цены адаптации |
| Обслужить неодинаковые LLM-запросы без перегрузки инстансов | [Llumnix, OSDI2024](https://www.usenix.org/system/files/osdi24-sun-biao.pdf) live request/KV migration | Завершённые генерации с приемлемыми задержками |

Полные native workflows с экспертом — допустимые готовые решения. Paper results не являются нашими измерениями; исторические методы не выдаются за новые статьи. CarbonFlexv1 не смешивается с текущей переименованной Flexv2. Ray reconstruction не покрывает произвольные side effects и потерю owner. [Карточки и ограничения чтения](breadth-rotation-136.json), [сверка](evidence/136-breadth-review-root.json).

Два возможных переноса для поиска ближайших решений:

- Selective recovery и lineage для длинного агентного исследования: пересчитать выводы от опровергнутого источника, сохранив независимые результаты. Нужно проверить provenance/workflow/agent rollback prior art; недетерминированность и внешние эффекты не позволяют просто считать replay безопасным.
- Causal intervention для инженерных рекомендаций: обосновывать эффект на целую операцию. SQL-анализатор — возможное приложение, но runtime/language границы Coz требуют отдельного подхода.

Это авторские гипотезы, не установленные новые методы. Новая система не выбиралась, ничего из этого не запускалось.

Отдельная проверка прошлого прохода: [OpenRewrite quickstart](https://docs.openrewrite.org/running-recipes/getting-started) уже описывает совместное изменение API usages и dependency coordinates; [Renovate](https://docs.renovatebot.com/configuration-options/#postupgradetasks) имеет post-upgrade hooks. Простое соединение этих действий нельзя объявлять концептуальной новизной. Конкретная установленная межинструментальная интеграция не проверена. [Точный scope](evidence/136-nearest-solution-root.json).

[Шесть задач135](breadth-rotation-135.md) и [полная карта130](thesis-landscape-130.md) сохранены. Дальше — сравнение этих разных возможностей и проверка ближайших целых решений для пересечений, без автоматического углубления в очередной toy contract.

# 041: строки-основания для одного COUNT scope

```sh
/nix/store/vx6v2gs8a35vwcp86syxrr4sqp2wx523-python3-3.13.15-env/bin/python vkr-research/work/experiments/041/rows/run.py
```

`generate.py` реально разбирает SQL через установленный SQLGlot28.9.0, проверяет узкую форму AST и строит contributor SELECT. Он снимает GROUP/COUNT, сохраняет JOIN predicate, добавляет group selection и отдельные PK для двух scan occurrences. Это не regex/printed-plan parsing и не заранее записанные строки результата. Полные входы, generated SQL и occurrence mapping сохранены.

Оба запроса и вся fixture явно авторские, по self-join/city/group механизму ProvSQL `sr_why.sql` (source blob указан в inputs.json). Полная внешняя fixture не собиралась, ProvSQL extension не запускался. Это легальные запросы и выбранная задача «почему count для Paris такой», **не antipattern-positive labels**. В текущий Analyzer/RelNode/DBeaver код прототип не интегрирован.

Native PG18.6 создаётся в отдельном временном cluster, только private Unix socket, TCP отключён. PK id/nullability/constraint validity/immediacy реально прочитаны из catalog до генерации; binding ограничен этой фиксированной fixture без других writers. OID — локальное наблюдение. Импорт произвольного catalog, trusted live metadata и concurrency здесь не реализованы.

Исходный scoped COUNT даёт три Paris пары `(1,2),(1,3),(2,3)`. Авторский legal control без id-order restriction даёт девять ordered/self pairs, но шесть unordered base-support sets. Generated row count согласуется с COUNT(*); DISTINCT support sets нельзя считать числом derivations. NULL-city rows не участвуют в исходном equality join. Ничего не приписывается бизнес-намерению или минимальной причине ошибки.

`manual.sql` и `manual-control.sql` — отдельно написанные прямые SQL с другими aliases и WHERE join. Их результаты реально исполнены и сравнены с generated query через EXCEPT ALL в обе стороны: 0/0 в обоих случаях. Это проверка согласованности на данных; человека в baseline не было, преимущество в усилиях/понимании не измерялось.

Поддержка: ровно две aliased base scans, один direct group column, COUNT(*), INNER JOIN ON из column equality/less-than/AND, выбранный text key. Нет WHERE/других агрегатов, наружных join, nested queries, rollup/modifiers, why-not или общей provenance семантики. LEFT JOIN и SUM probes возвращают UNSUPPORTED. Проверки не доказывают полную безопасность для произвольного SQL.

После первого успешного native run добавлен positive guard для table/alias modifiers. Дополнительный COUNT guard сначала ошибочно отверг обычный COUNT(*) из-за SQLGlot internal `big_int=True`: это ошибка нашего AST guard, не unsupported PostgreSQL feature. `setup-guard-failure/` сохраняет error/logs/cleanup. После исправления только этого default marker те же inputs повторены; final raw/results/cleanup соответствуют текущему code. Это не новый независимый experiment.

Команды, stdout/stderr, server context и SQLSTATE сохранены. Final cleanup: stop0, pg_ctl status3, PID/socket/scratch отсутствуют. Никаких продуктовых исходников, пользовательских БД, расширений или сервисов не менялось.

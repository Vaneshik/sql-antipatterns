# Controlled witnesses074

Все три contracts авторские и скопированы в `frozen/` до выполнения; hashes и время — [freeze.json](freeze.json). Это локальная фиксация, не внешняя preregistration. Исходные contracts не изменились после результатов. [Manifest](manifest.json) содержит interpreter, PostgreSQL version, hashes и cleanup.

Из этой папки:

```sh
python3 data-witness.py
VKR_PG_BIN=/nix/store/flrwlz8saddhrcqy03csrxi28a3aa4bj-postgresql-18.6/bin python3 postgres-witness.py
```

Для PostgreSQL нужен доступный совместимый native bin directory и непривилегированный пользователь. Runner создаёт отдельный временный кластер, использует private Unix socket, выполняет только заданные fixture setup/read queries и останавливает/удаляет кластер в finally. Никаких credentials пользователя или существующей БД не используется. Общий subprocess timeout ограничивает операции harness; timing не является предметом эксперимента.

- [PG result](postgres-result.json): fixed training/post bags и input IDs совпали с oracle; all-active negative control не различает две модели. DISTINCT amount меняет north2/20 на1/10, fixture data сохранены. Нет learner answer, post0–4 score, slow workload, remediation или speedup result.
- [Data result](data-result.json): все4 предзаданных candidate outcomes совпали. Proxy3 у ошибочных A/C против2 у правильного B; D совпадает по count2, но имеет неверный identity/status состав. Это независимая реализация объявленной toy proxy, не исполнение MOAR-кода или доказательство его бага.

Полезность механизма, пользователя или UI не измерялась. These are finite boundary witnesses, not three implemented methods.

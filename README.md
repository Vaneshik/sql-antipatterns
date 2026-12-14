# SQL-антипаттерны для PostgreSQL

ВКР о поиске лишней работы и логических ошибок в SQL. Анализатор сопоставляет дерево запроса PostgreSQL с логическим планом Apache Calcite и проверяет, когда можно предложить правку.

[Веб-демо](https://antipatterns.vnshk.ru/) · [Исследование](research/) · [Результаты](research/benchmarks-0.8.0/) · [Навык Codex](skills/sql-antipatterns/SKILL.md)

**DBeaver** показывает причину, план и SQL до и после правки. Изменение можно отменить через Undo.

**Codex** использует тот же движок через `$sql-antipatterns`. Команда читает файлы без подключения к БД и без выполнения SQL.

## Бенчмарки · TBD

В SQL-RewriteBench версия 0.8.0 предложила 172 правки на 180 запросов. В 168 завершённых парах результаты совпали. Ещё четыре пары не уложились в лимит 90 секунд.

<details>
<summary>Сборка и запуск на macOS</summary>

Нужны JDK 21, Maven и Python 3.13. Из корня репозитория выполните

```sh
export JAVA_HOME="$(/usr/libexec/java_home -v 21)"
python3.13 -m venv demo/target/analysis-venv
source demo/target/analysis-venv/bin/activate
python3 -m pip install -r demo/requirements.txt
mvn -f demo/pom.xml package
python3 demo/evaluation/verify_local.py
```

**Codex.** Подключите навык один раз. Ссылка должна указывать на эту рабочую копию.

```sh
mkdir -p "$HOME/.agents/skills"
skill="$HOME/.agents/skills/sql-antipatterns"
test ! -e "$skill" && test ! -L "$skill" && ln -s "$PWD/skills/sql-antipatterns" "$skill"
```

В новом чате на открытом примере попробуйте

> $sql-antipatterns Проверь demo/examples/join-fanout.sql и demo/examples/distinct-join.sql по схеме demo/examples/schema.sql.

**Для закрытого SQL** используйте обычный терминал вне Codex и локальные файлы. Содержимое чата и вывод инструментов могут попасть в контекст модели. На macOS режим `--private` требует системного запрета сети для анализатора и завершает работу, если изоляция недоступна.

```sh
python3 -I -S -B "$HOME/.agents/skills/sql-antipatterns/scripts/check.py" --private --schema schema.sql query.sql
```

Без `--schema` доступны синтаксис и структурные замечания. Для плана нужны актуальные `CREATE TABLE` с типами и ключами. Локальный анализ не видит статистику и политики доступа. `--details` выводит объяснения и текст SQL в терминал.

**DBeaver.** Установите DBeaver в `/Applications`. Запуск создаёт отдельный профиль.

```sh
python3 dbeaver/build.py
python3 dbeaver/run.py
```

Для установки в основной профиль выберите **Help → Install New Software → Add → Archive** и `dbeaver/target/sql-antipatterns-0.8.1.zip`. Убедитесь, что DBeaver видит Python с зависимостями проекта. В редакторе SQL нажмите **⌘⌥A**.

</details>

## DBeaver

![Рекомендации](dbeaver/screenshots/recommendations.png)

<details>
<summary>Сравнение SQL и логический план</summary>

![SQL до и после правки](dbeaver/screenshots/sql-diff.png)

![Логический план](dbeaver/screenshots/logical-plan.png)

</details>

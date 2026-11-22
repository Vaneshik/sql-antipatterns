# 035: простой исполняемый AST baseline

Запущен установленный SQLGlot 28.9.0. Источники SQLGlot v30.12.0 в competitor scout — отдельные данные; эта версия здесь не устанавливалась и не запускалась.

```sh
/nix/store/vx6v2gs8a35vwcp86syxrr4sqp2wx523-python3-3.13.15-env/bin/python -I vkr-research/work/experiments/035/baseline/sqlglot_features.py > vkr-research/work/experiments/035/baseline/output.json
/nix/store/vx6v2gs8a35vwcp86syxrr4sqp2wx523-python3-3.13.15-env/bin/python -I vkr-research/work/experiments/035/baseline/compare.py > vkr-research/work/experiments/035/baseline/comparison.json
```

Входы взяты из уже выполненных прототипов: два window inputs и два array inputs. Два случая — внешние, два — явно авторские controls. Скрипт читает только SQL и origin; ручные oracle labels не используются как features. Первоначальный вывод для трёх входов сохранён в `initial-three-inputs.json`; финальный запуск включает существующий window control.

Из AST извлекаются function/order/frame/output alias и длины простых литеральных массивов. Небольшая таблица по явному PostgreSQL-контракту классифицирует только выбранные frame forms и padding advice. Default frames, EXCLUDE, другие frame forms и неизвестные длины не интерпретируются. Намерение пользователя остаётся UNKNOWN. Нет type inference, DB/JVM/ORM/solver execution, проверки SQL equivalence или human utility.

Это независимый исполняемый простой baseline. Совпадение с typed visitor показывает достаточность AST для этих ограниченных advice classes; оно не доказывает общую ненужность validated Rel/Rex, типов или bindings.

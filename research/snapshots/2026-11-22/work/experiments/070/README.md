# Три конечных контрпримера070

Это авторские fixtures, не внешний dataset, реальные logs или user study. Скрипты используют только Python standard library и не изменяют БД/проект. Проб три, каждая выполнена дважды; повторный stdout совпал побайтно. Hashes и interpreter: [manifest](manifest.json).

```sh
python3 attribution-witness.py > attribution-witness-result.json
python3 cohort-witness.py > cohort-witness-result.json
python3 entity-witness.py > entity-witness-result.json
```

Запускать из этой папки. Результаты:

- [Атрибуция](attribution-witness-result.json): одинаковые видимые records, разные stipulated accounts; trusted receipt различает histories только при заданном trust contract.
- [Популяция](cohort-witness-result.json): изменение общей доли3/10, для общих locations0. Обе величины корректны для разных явно заданных вопросов.
- [Сопоставление](entity-witness-result.json): три admitted partitions имеют2/2/3 entities; threshold2 устойчив в них, но не во всех пяти partitions. Истинность admitted set не установлена вычислением.

Выводы ограничены этими конечными конструкциями. Нет causal inference, данных о reviewer costs, logging-system conformance, query correctness или измеренной пользы. Это проверки границ выводов, не benchmark трёх методов.

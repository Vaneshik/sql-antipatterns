# Четыре метода и отдельная попытка CDC

| Задача | Известный подход | Граница результата |
|---|---|---|
| Разобрать трудно повторяемый сбой | rr, запись и обратная отладка | Одно исполнение, не все schedules |
| Удешевить динамический поиск гонок | Статическое сокращение TSan instrumentation | Нужна сохранность обнаружения и пригодности reports |
| Сравнить объяснения данных | Analysis of Competing Hypotheses | Не голосование и не доказанный эффект всей процедуры |
| Выяснить информированные предпочтения | Deliberative Polling | Изменение мнения не фактическая правильность |

[Concurrency sources](evidence/151-concurrency-methods-sol.json), [collaboration sources](evidence/151-collaboration-methods-sol.json), [root review](evidence/151-breadth-review-root.json). Методы прочитаны, собственных испытаний их полезности нет.

Отдельно сохранена [попытка native CDC](evidence/151-delivery-runtime-sol.json): оба Server image pull завершились TLS timeout. JDBC source3.6 проверен статически, packaged runtime и выходные строки неизвестны. Oracle149 сохранён побайтно. Контейнеры и сеть опыта не создавались.

По замечанию пользователя следующий проход расширяет набор задач и тем, без дальнейшего углубления CDC. [Полная карта150](thesis-landscape-150.md) сохранена.

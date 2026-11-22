# Возвращённые направления: обучение, воспроизведение, понимание — 092

Ротация трёх ранних линий из [общей карты087](thesis-landscape-087.md). Это дополнение к сравнению090–091, а не замена портфеля или новый shortlist.

| Задача | Реально прочитанный механизм | Наш возможный перенос | Граница | Сильная готовая опора |
|---|---|---|---|---|
| **Самостоятельное чтение SQL** | SQL Puzzles, CHI2024: learner собирает statement из фрагментов, получает LCS либо execution feedback. | Построение учеником logical dataflow фиксированного SQL, затем самостоятельное чтение другого запроса. | Известная сборка блоков; источник измеряет краткосрочное написание, не наш reading transfer. | SQL Parsons и обычные trace/diagram exercises с теми же знаниями и временем. |
| **Приватное воспроизведение сбоя** | AST2024 Android trace substitution: заменить input values и повторить исходный failure test. | Клиентский substitute-test/report вместо одного masked dump. | Замена+replay уже известны. Сохранение симптома, раскрытие данных и полезность получателю проверяются отдельно. | Готовый replay framework + тот же sanitizer/generator и manually authored synthetic repro. |
| **Понимание незнакомого SQL** | Concern Graphs, ICSE2002: developer исследует structural links и вручную сохраняет concern-specific graph. | Выбирать и сопоставлять SQL fragments вокруг явно заданных гипотез о функции запроса. | Граф структурных связей не устанавливает авторское намерение. Исторический prototype не объявлен современным готовым приложением. | Native plan/QueryVis/IDE references и ручная concern map с теми же вопросами и данными. |

## Что отделено от гипотез

Учебный источник — [SQL Puzzles, CHI2024](https://www.zihanwu.com/files/micro-parsons-sql.pdf). Его writing tests не доказывают reading transfer или длительное сохранение навыка. Root сверил механизм и ограничения; различающиеся сообщённые n не объединены в одно число.

В [Android substitution study](https://arxiv.org/html/2402.07460v1) изучены заменённые значения в GUI-тестах. Это источник метода, не наша выполненная проверка. Частота неповторения исходного значения не является полной гарантией приватности.

[Concern Graphs, ICSE2002](https://www.cs.mcgill.ca/~martin/papers/icse2002.pdf) дают известный способ выборочного исследования структурных зависимостей. SQL-перенос авторский; usage и lineage не раскрывают business purpose автоматически.

Полные карточки: [обучение](evidence/092-learning-breadth.json), [воспроизведение](evidence/092-private-reproduction-breadth.json), [понимание legacy SQL](evidence/092-legacy-understanding-breadth.json), [общий JSON](retained-families-092.json). Новых локальных упражнений, replay или исследований с участниками в092 не было.

Следующий шаг — несколько разных комбинаций по всей карте, преимущественно из других ранних задач. Эти три не назначаются автоматически следующими прототипами.

# Варианты ВКР: широкий проход

Двенадцать разных задач вне одной цепочки SQL-примеров. Это варианты для сравнения, включая известные области: новизна и преимущество доработок пока не установлены. Готовые системы считаются основой, которую можно использовать.

| Область | Возможный результат ВКР | Готовая основа |
| --- | --- | --- |
| Инциденты | Согласование действий нескольких инженеров при восстановлении сервиса | [SRE incident process](https://sre.google/workbook/incident-response/) |
| Восстановление приложений | Пакет восстановления, доводящий backup до работающих пользовательских операций | [Velero + app runbooks](https://velero.io/docs/main/disaster-case/) |
| Конкурентный backend | Компонент с ограниченными очередями и явным поведением при отмене/перегрузке | [Tokio channels/manager](https://tokio.rs/tokio/tutorial/channels) |
| Обработка очередей | Выбор Deployment/Jobs и политики ресурсов для полезной завершённой работы | [KEDA + Kubernetes Jobs/HPA](https://keda.sh/docs/2.18/concepts/scaling-deployments/) |
| ИИ-агенты | Продолжение repo-задачи после вмешательства человека | [Готовый coding agent + review](https://docs.github.com/en/copilot/concepts/copilot-surfaces/copilot-on-github) |
| Code review | Законченный review с различающими примерами поведения и исправленным PR | [Google review process + GitHub/Gerrit](https://google.github.io/eng-practices/review/reviewer/navigate.html) |
| Освоение репозитория | Маршрут до первой правильной самостоятельной правки и следующей задачи без помощи | [DevContainers + IDE + docs/tests](https://code.visualstudio.com/docs/devcontainers/containers) |
| Архитектурные решения | Обсуждение альтернатив через конкретные конфликтующие требования/истории | [MADR + model counterexamples](https://adr.github.io/madr/) |
| Изменения сети | Проверка последствий конфигурационного изменения до применения | [Batfish](https://batfish.readthedocs.io/en/latest/notebooks/linked/introduction-to-forwarding-change-validation.html) |
| Архитектура безопасности | Сопровождение threat model по мере изменения архитектуры | [OWASP pytm](https://github.com/OWASP/pytm) |
| Совместная запись данных | Организация независимых producers одной lake table | [Delta Lake](https://docs.delta.io/concurrency-control/) |
| Переносимая сборка | Сборка и пригодный релиз для разных целевых платформ | [Meson cross compilation](https://mesonbuild.com/Cross-compilation.html) |

[Полные краткие карточки](broad-opportunities-197.json) содержат условную идею, данные для проверки, ограничения для одного автора и пересечения с уже известным. [Режим дальнейшей работы](evidence/197-breadth-policy-root.json): разные задачи, статьи и готовые решения; углубление по конкретной причине.

Для части направлений результатом может быть инженерная интеграция или качественный корпус/эмпирическое сравнение. Новый алгоритм не обязателен. Работоспособность инструмента и человеческая польза проверяются отдельно. SQL-проект сохранён как один из вариантов, а не ограничение всего поиска.

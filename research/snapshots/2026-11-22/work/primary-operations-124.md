# Новые операции из первичных работ

| Метод | Что конкретно делает | Отличие от прежнего workflow |
|---|---|---|
| [RESULTDB / Extending SQL to Return a Subdatabase](https://bigdata.uni-saarland.de/publications/Nix,%20Dittrich%20-%20Extending%20SQL%20to%20Return%20a%20Subdatabase.pdf),2025 | Возвращает связанные сокращённые relations вместо одного развёрнутого результата | Меняет resultmodel/retrieval, а не проверяет уже готовый export. Consumer и postjoin входят в полную стоимость |
| [TouchScribe](https://guoanhong.com/papers/CHI26-TouchScribe.pdf),CHI2026поauthorPDF | Hand/object interaction выбирает предмет и тип живого невизуального описания | Получает новые физические наблюдения, а не только перестраивает известную chart model. Перенос на SQL/графы не установлен |
| [MARTE](https://www.net.in.tum.de/fileadmin/bibtex/publications/papers/hauser_rep2025.pdf),2025 | Записывает controllerrequests для повтора либо сохраняет editable scripts для новой серии измерений | Исполняет стендовый эксперимент; это более конкретный backend, чем подготовка publication release procedure |

Это три разных **известных исследовательских механизма**, впервые содержательно прочитанных в нашем обзоре. Они не являются тремя новыми изобретениями ВКР. [Карточки](primary-operations-124.json) фиксируют точные разделы method/example/evaluation, предпосылки и полноценные готовые альтернативы.

[Root difference review](evidence/124-operation-review-root.json) проверяет различия с123. [Независимое чтение MARTE](evidence/124-marte-root.json) отделяет controller replay от полного capture состояния и демонстрацию QUIC от общего эффекта воспроизводимости. TouchScribeописание8BLVучастников — source lab study, не наше наблюдение или сравнительная польза. RESULTDBне безусловная перепись произвольного SQL; семантика результата и условия snapshots/keys должны быть явными.

Доступны первичные PDF; готовые artifact/code/install маршруты пока не проверены. Методы здесь не устанавливались и не запускались; document-reading tools не считаются исполнением прототипов. [Полная карта121](thesis-landscape-121.md) и прежние задачи сохранены.

Следующий проход — авторские готовые реализации/артефакты: README и один usage/setup документ, поддержанные входы/выходы, зависимости и фактически доступные версии. Наличие репозитория не означает рабочую установку; API/оборудование и публикация требуют отдельного учёта.

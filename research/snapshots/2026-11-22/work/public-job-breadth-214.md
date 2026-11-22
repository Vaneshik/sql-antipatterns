# Разные публичные задачи — 214

Девять вариантов в трёх поисковых ветвях: доступность, сети/edge, научное и инженерное ПО. Каждая карточка связывает конкретный публичный эпизод с готовой основой и возможным целым результатом ВКР. Эпизод не доказывает распространённость или актуальный дефект.

| Работа | Готовая основа | Публичный эпизод |
|---|---|---|
| Доступная история субтитров | [LiveCaptions](https://github.com/abb128/LiveCaptions) | [Отчёт/запрос](https://github.com/abb128/LiveCaptions/issues/113) |
| Управление окнами глазами | [OptiKey](https://github.com/OptiKey/OptiKey) | [Отчёт/запрос](https://github.com/OptiKey/OptiKey/issues/926) |
| Чтение PDF-таблиц экранным диктором | [Tabula и PDF readers](https://github.com/tabulapdf/tabula) | [Отчёт/запрос](https://github.com/nvaccess/nvda/issues/11920) |
| Личная сеть в поездке через captive portal | [Travelmate](https://github.com/openwrt/packages/blob/master/net/travelmate/README.md) | [Отчёт/запрос](https://github.com/openwrt/packages/issues/28646) |
| Передача сетевого опыта другому человеку | [Containerlab Apps](https://srl-labs.github.io/containerlab-app/docs/guides/labs/) | [Отчёт/запрос](https://github.com/srl-labs/containerlab/issues/1685) |
| Подготовка установок для LAN-встречи | [LanCache](https://github.com/lancachenet/docker-compose/blob/master/README.md) | [Отчёт/запрос](https://github.com/lancachenet/monolithic/issues/192) |
| Коррекция масок микроскопии | [napari](https://github.com/napari/docs/blob/main/docs/howtos/layers/labels.md) | [Отчёт/запрос](https://github.com/napari/napari/issues/5747) |
| Выбор внутренних поверхностей CAD | [FreeCAD FEM](https://github.com/FreeCAD/FreeCAD-documentation/blob/main/wiki/FEM_ConstraintFixed.md) | [Отчёт/запрос](https://github.com/FreeCAD/FreeCAD/issues/6085) |
| Запись редких событий цифрового сигнала | [PulseView/libsigrok](https://sigrok.org/doc/pulseview/unstable/manual.html) | [Отчёт/запрос](https://github.com/sigrokproject/pulseview/issues/125) |

В [полных карточках](public-job-breadth-214.json) сохранены ожидаемый законченный результат, гипотеза вклада, сильный baseline и условия отказа. Это девять задач, а не девять новых методов: история субтитров и запись сигнала используют сходные идеи ограниченного потока; перенос сетевого опыта пересекается с уже известной воспроизводимостью.

Возможны разные виды вклада: сравнение взаимодействий, пространственный выбор, потоковая обработка или распределение ресурсов. Готовое решение может полностью закрыть задачу — тогда отдельная разработка не нужна.

Проверка состояния: Containerlab issue уже закрыт completed; старый отчёт не представлен как нынешняя неисправность. Источники OptiKey, PDF, FreeCAD и PulseView имеют явные ограничения версии/давности. Запрос PulseView касается continuous capture; редкий сбой — предложенный сценарий, а не сообщение пользователя. [Границы](evidence/214-review-root.json).

Программы и приборы не запускались, участники не привлекались. [Предыдущий широкий обзор](breadth-overview-213.md), [полная сохранённая карта](thesis-landscape-210.md), [очередь](current-question-queue.json).

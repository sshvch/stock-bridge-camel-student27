# Stock Bridge — интеграция склада

Приложение на Java 21, Apache Camel и PostgreSQL. Первый маршрут получает остатки из CMS и сохраняет их в собственной базе. Второй строит отчёт по всей истории и отправляет его в учебный Report API.

```mermaid
flowchart LR
    CMS[CMS склада] -->|Постраничный запрос| Load[collect]
    Load --> DB[(История PostgreSQL)]
    DB --> CSV[CSV из всех записей]
    CSV -->|По команде submit| Report[Report API]
```

## Запуск с учебным аккаунтом

Нужен запущенный Docker Desktop. Открой терминал в папке проекта.

1. Сделай копию `.env.example` с именем `.env`. В PowerShell команда выглядит так: `Copy-Item .env.example .env`.
2. Проверь учебный логин и заполни `WAREHOUSE_API_PASSWORD`. Спецсимволы безопаснее задавать в одинарных кавычках, например `WAREHOUSE_API_PASSWORD='значение из ведомости'`. Если преподаватель сообщит новый адрес API, обнови `WAREHOUSE_API_URL` в `.env`. Файл `.env` остаётся локальным.
3. Получи детали и сформируй CSV. Первая сборка может занять несколько минут.

   ```sh
   docker compose -p stock-course run --build --rm app collect
   ```

4. Проверь файл `reports/warehouse.csv`. Для сдачи выполни отдельную команду и посмотри ответ проверяющей системы в терминале.

   ```sh
   docker compose -p stock-course run --rm app submit
   ```

В ответе `submit` поле `period` показывает, за какой период проверен отчёт. Когда преподаватель сменит набор данных, повтори `collect` и `submit` с тем же именем проекта `stock-course`. Команда `docker compose -p stock-course down` сохраняет базу при остановке. Флаг `-v` удаляет том с историей.

## Как работает приложение

- `collect` использует Basic Auth и получает `/cms/spares` страницами по 10 деталей. Сначала загружает весь набор, после чего одной транзакцией добавляет новые детали и обновляет существующие по коду. Детали, пропавшие из CMS, остаются в таблице `warehouse_parts`.
- `submit` заново формирует отчёт из базы, получает токен через `POST /auth/token` и отправляет файл через `POST /report/csv`. Программа печатает ответ и завершает работу. Результат также можно посмотреть в Swagger через `GET /students/{studentId}/results`.
- CSV сохраняется в UTF‑8 без заголовка. Разделитель `;`, перевод строки LF. Порядок полей — `spareCode`, `spareName`, `spareDescription`, `spareType`, `spareStatus`, `price`, `quantity`, `updatedAt`.

## Демо без учебного аккаунта

Первая команда читает первый вымышленный набор. Вторая проверяет CSV локальным демосервером. Вывод содержит `demo: true`, а файл сохраняется в `reports/demo.csv`.

```sh
docker compose -p stock-demo --env-file .env.demo run --build --rm app collect
docker compose -p stock-demo --env-file .env.demo run --rm app submit
```

В первом отчёте 12 деталей. Измени `WAREHOUSE_DEMO_PERIOD=1` на `WAREHOUSE_DEMO_PERIOD=2` в `.env.demo` и выполни обе команды снова. Во втором отчёте будет 13 деталей: исчезнувшая деталь остаётся в базе, одна обновляется и одна добавляется. Демо и учебный запуск используют разные тома PostgreSQL.

## Сдача преподавателю

Выложи исходники проекта в публичный GitHub-репозиторий и передай преподавателю ссылку. Отчёт за каждый период передаётся командой `submit`. Файлы `.env` и `reports/` исключены из Git.

[Swagger учебного сервера](http://212.237.218.162:8080/swagger-ui/index.html)

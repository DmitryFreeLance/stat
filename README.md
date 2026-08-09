# Social Stats Telegram Bot

Java 21 Telegram-бот в режиме long polling. Бот показывает суммарную статистику публикаций
Instagram за выбранный с помощью inline-календаря диапазон дат и хранит историю отчётов в SQLite.

## Что реализовано

- все меню, выбор соцсети и календарь — inline-кнопки;
- диапазон дат включительный и относится к дате публикации поста;
- сумма просмотров, лайков, комментариев и репостов/отправок;
- пагинация списка публикаций Instagram;
- SQLite для состояния диалогов и истории отчётов;
- публичный доступ для всех пользователей по умолчанию; при необходимости доступ можно ограничить по Telegram user ID;
- фоновое построение отчётов: long polling не блокируется;
- заготовки кнопок для ВКонтакте, YouTube, TikTok и Telegram.

Метрики публикации являются накопленными на момент построения отчёта. Например, отчёт за январь
выбирает опубликованные в январе посты и суммирует их текущие lifetime-метрики.

## Почему нет логина и пароля Instagram

Официальный Instagram API не принимает логин и пароль аккаунта от серверного приложения.
Нужен Instagram Professional account (Business или Creator), приложение Meta и user access token
с доступом к insights. Неофициальная авторизация логином/паролем нестабильна, может вызвать checkpoint
или блокировку аккаунта и не используется в проекте.

Если пароль был опубликован в переписке или репозитории, его необходимо сменить. Секреты задаются
только переменными окружения; `.env` исключён из Git и Docker build context.

## Настройка

1. Создайте Telegram-бота через `@BotFather` и получите токен.
2. В Meta for Developers создайте Business-приложение со сценарием управления Instagram.
3. Свяжите профессиональный Instagram-аккаунт с Facebook Page и получите Page Access Token через
   Facebook Login с правами `instagram_basic`, `instagram_manage_insights`, `pages_show_list` и
   `pages_read_engagement` (в production может потребоваться App Review).
4. Скопируйте пример и заполните секреты локально:

```bash
cp .env.example .env
```

Минимальные переменные:

```dotenv
TELEGRAM_BOT_TOKEN=token_from_botfather
# Пусто — доступ разрешён всем пользователям
ALLOWED_TELEGRAM_USER_IDS=
INSTAGRAM_ACCESS_TOKEN=long_lived_meta_token
INSTAGRAM_USER_ID=17840000000000000
INSTAGRAM_API_MODE=facebook
INSTAGRAM_API_VERSION=v26.0
REPORT_TIMEZONE=Asia/Novosibirsk
```

Для режима `facebook` значение `INSTAGRAM_USER_ID` обязательно: это поле
`instagram_business_account.id` из запроса `/me/accounts`.
Пустой `ALLOWED_TELEGRAM_USER_IDS` открывает доступ к боту всем пользователям.

## Сборка и запуск через Docker

```bash
docker build -t social-stats-bot:latest .
docker volume create social-stats-data
docker run -d \
  --name social-stats-bot \
  --restart unless-stopped \
  -e TELEGRAM_BOT_TOKEN='TOKEN_FROM_BOTFATHER' \
  -e INSTAGRAM_ACCESS_TOKEN='LONG_LIVED_META_TOKEN' \
  -e INSTAGRAM_USER_ID='INSTAGRAM_BUSINESS_ACCOUNT_ID' \
  -e INSTAGRAM_API_MODE='facebook' \
  -e INSTAGRAM_API_VERSION='v26.0' \
  -e REPORT_TIMEZONE='Asia/Novosibirsk' \
  -e ALLOWED_TELEGRAM_USER_IDS='' \
  -v social-stats-data:/data \
  social-stats-bot:latest
```

Чтобы секреты не попадали в историю shell и `docker inspect`, безопаснее оставить вариант
`--env-file .env`. Логин и пароль Instagram в контейнер не передаются: официальный API принимает
только access token.

Логи и остановка:

```bash
docker logs -f social-stats-bot
docker stop social-stats-bot
```

Обновление контейнера:

```bash
docker build -t social-stats-bot:latest .
docker rm -f social-stats-bot
docker run -d \
  --name social-stats-bot \
  --restart unless-stopped \
  --env-file .env \
  -v social-stats-data:/data \
  social-stats-bot:latest
```

## Локальная проверка

```bash
mvn test
mvn package
TELEGRAM_BOT_TOKEN=... INSTAGRAM_ACCESS_TOKEN=... java -jar target/social-stats-bot.jar
```

База по умолчанию создаётся в `data/statbot.db`, в контейнере — `/data/statbot.db`.

## Управление ботом

Отправьте боту `/start` (или любое сообщение), после чего взаимодействуйте только inline-кнопками:

1. **Новый отчёт**.
2. **Instagram**.
3. Выберите начало периода в inline-календаре.
4. Выберите окончание периода.
5. Дождитесь итогового сообщения.

Если Instagram не поддерживает конкретную метрику для некоторого типа публикации, бот явно покажет
предупреждение, а недоступное значение учтёт как `0`.

## Структура расширения

Новые соцсети добавляются отдельными providers по образцу `InstagramAnalyticsProvider`. Таблица
`reports` уже хранит название сети, поэтому схему SQLite менять для этого не потребуется.

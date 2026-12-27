# Боты в Mayas

Бот умеет читать сообщения в группах и каналах, куда его добавили, и отвечать в них. Экрана для создания ботов в приложении я пока не нашёл, так что всё делается запросами.

## Как завести бота

Сначала создай его через `/bot/create` (все запросы для управления [в конце](#управление-ботами)). Юзернейм должен быть от 5 до 32 символов, только `a-z`, `0-9` и `_`, и заканчиваться на `bot`. Токен придёт в ответе, сохрани его сразу.

Потом добавь бота в чат через `/bot/add-to-chat`. Для этого нужно быть владельцем или админом чата, и в личку бота добавить не получится.

Проверить, что токен рабочий, можно так:

```bash
export BASE="https://mayas-kruto-lol.mayasapp.workers.dev"
export BOT_TOKEN="botId:secret"

curl -X POST "$BASE/bot/api" \
  -H "Authorization: Bot $BOT_TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"method":"getMe"}'
```

Всё общение с ботом идёт через один адрес, `POST /bot/api`. Название метода кладёшь в `method`, параметры в `params`.

```json
{"method": "sendMessage", "params": {"chatId": "…", "text": "Привет"}}
```

Если всё прошло, вернётся `{"ok": true, "result": …}`, а если нет, то `{"ok": false, "error": "КОД"}`.

## Права

| Право | Что даёт | По умолчанию |
|---|---|---|
| `messages:send` | `sendMessage` | да |
| `messages:read` | `getUpdates` | да |
| `chats:read` | `getChat` | нет |

## Методы

### getMe

Ничего передавать не надо. В ответе `botId, name, username, permissions, commands, createdAt`.

### setMyCommands

Передаёшь в `commands` список вида `{command, description}`, максимум 50. В команде можно `a-z`, `0-9` и `_`, до 32 символов, а слэш в начале сервер уберёт сам. Описание длиннее 256 символов обрежется. Если команда не подходит по формату, она пропадёт без ошибки, так что сверяйся со списком в ответе.

### getChat

Нужен только `chatId`. В ответе `chatId, type, title, description, username, memberCount`.

### getUpdates

| Параметр | Описание |
|---|---|
| `offset` | время в миллисекундах; придут сообщения новее этой отметки; если не передать, то за последнюю минуту |
| `limit` | 1–100, по умолчанию 50 |

На каждое сообщение приходит: `updateId, chatId, messageId, chatType, from {id, name}, text, hasMedia, date`.

В следующий раз передай в `offset` самый большой `updateId` из тех, что получил. Последнее сообщение иногда прилетает второй раз, поэтому проверяй пару `chatId` и `messageId`, чтобы не ответить дважды.

Вебхуков нет, сервер надо опрашивать самому. Системные сообщения и сообщения других ботов сюда не попадают, и смотрит сервер максимум 25 чатов.

### sendMessage

| Параметр | Описание |
|---|---|
| `chatId` | чат, куда добавлен бот |
| `text` | непустой, до 4096 символов |
| `silent` | `true` передаётся в пуш как тихое сообщение |

В ответе `messageId` и `chatId`. В чаты с Signal E2EE бот писать не может.

## Что видит бот

Если у бота есть `messages:read`, сообщения из облачных чатов он получает уже расшифрованными. Имей это в виду, когда добавляешь чужого бота к себе в чат.

## Лимиты

У одного человека может быть до 5 ботов, а в одном чате до 10. Бот может делать примерно 30 запросов за 10 секунд и отправлять около 20 сообщений в минуту в один чат. Цифры по частоте плавают, потому что каждый экземпляр Worker считает у себя в памяти.

## Ошибки

| HTTP | Код |
|---|---|
| 400 | `method is required`, `commands must be an array`, `INVALID_TEXT` |
| 401 | `Missing Authorization: Bot <token>`, `Invalid token` |
| 403 | `PERMISSION_DENIED` |
| 404 | `CHAT_NOT_FOUND`, `UNKNOWN_METHOD` |
| 409 | `E2EE_CHAT_BOT_SEND_UNSUPPORTED` |
| 429 | `RATE_LIMITED`, `SEND_RATE_LIMITED` |

## Эхо-бот для старта

Повторяет всё, что ему пишут. Токен берёт из переменной `BOT_TOKEN`, нужна библиотека `requests`.

```python
import os
import time
import requests

BASE = "https://mayas-kruto-lol.mayasapp.workers.dev"
HEADERS = {"Authorization": f"Bot {os.environ['BOT_TOKEN']}"}


def call(method, **params):
    response = requests.post(f"{BASE}/bot/api", headers=HEADERS, json={"method": method, "params": params}, timeout=30)
    data = response.json()
    if not data.get("ok"):
        raise RuntimeError(data.get("error"))
    return data["result"]


offset = int(time.time() * 1000)
seen = set()

while True:
    try:
        for update in call("getUpdates", offset=offset):
            offset = max(offset, update["updateId"])
            key = (update["chatId"], update["messageId"])
            if key in seen or not update["text"]:
                continue
            seen.add(key)
            call("sendMessage", chatId=update["chatId"], text=update["text"])
    except (requests.RequestException, RuntimeError, ValueError) as error:
        print(error)
    time.sleep(3)
```

## Управление ботами

Здесь уже нужен не токен бота, а твой `Authorization: Bearer <Firebase ID token>`.

| Путь | Тело |
|---|---|
| `/bot/create` | `name` (1–64), `username`, `permissions?` |
| `/bot/list` | `{}` |
| `/bot/rotate-token` | `botId` |
| `/bot/delete` | `botId` |
| `/bot/add-to-chat` | `chatId, username` |
| `/bot/remove-from-chat` | `chatId, botId` |

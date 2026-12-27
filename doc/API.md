# маяммаямямяамя API

Тут все запросы, которые Android-клиент шлёт на сервер. Писал по коду клиента, поэтому в ответах только те поля, которые приложение читает. Про ботов отдельно в [BOT_API.md](BOT_API.md).

## С чего начать

Сервер живёт на `https://mayas-kruto-lol.mayasapp.workers.dev`. Если он недоступен, клиент идёт через relay `https://mayas-relay-mayas.onreza.app`.

Почти всё это `POST` с JSON (кроме `GET /health`, `GET /ws` и файлов), а в заголовке нужен `Authorization: Bearer <Firebase ID token>`. При ошибке приходит `{"error": "КОД"}`.

На `401` обнови токен и попробуй ещё раз. Коды `429`, `503`, `504`, `UPSTREAM_TIMEOUT` и `REQUEST_DEADLINE_EXCEEDED` обычно временные. С покупками и отправкой сообщений осторожнее, потому что первый запрос мог дойти, даже если ответа ты не увидел.

## Сообщения

| Путь | Тело | Ответ |
|---|---|---|
| `/cloud-chat/send` | `chatId, messageId, payload` | - |
| `/cloud-chat/edit` | `chatId, messageId, text` | - |
| `/cloud-chat/delete` | `chatId, messageId` | - |
| `/cloud-chat/clear` | `chatId, deleteChat` | `deletedCount, done` |
| `/cloud-chat/receipts` | `chatId, field` (`readBy`/`viewedBy`), `messageIds` (до 200) | - |
| `/cloud-chat/decrypt-batch` | `chatId, messageIds` (до 50) | `messages[{messageId, payload}]` |
| `/cloud-chat/decrypt-previews` | `chatIds` (до 50) | `previews` |
| `/cloud-chat/reset-signal` | `chatId` | - |
| `/reaction/toggle` | `chatId, messageId, emoji` | `action, limit, currentCount` |
| `/link/preview` | `url` | `title, description, host` |
| `/stats/message-sent` | `chatId, messageId` | - |
| `/stats/profile-messages` | `uid` | `visible, available, messagesSent` |

Поля `payload`: `text, type, replyToText, replyToName, messageStyle, messageEffect, animationId, forwardedFromName, mediaUrl, mediaUrls, mediaTypes, mediaKey, voiceUrl, voiceKey, voiceDuration, circleVideoUrl, circleVideoDuration, ttlSeconds, isPremium, isSilent, systemAction, systemRefMessageId, callType, callStatus, callDurationSec, viewedBy, scheduledFor`. Даты передавай в миллисекундах.

## Медиа

Сами файлы через Worker не идут. Сначала просишь ссылку у `/presign-upload`, отправив `{key, contentType}`, и получаешь `{uploadUrl, key}`. Потом заливаешь файл через `PUT` на `uploadUrl` с заголовками `Content-Type` и `x-amz-server-side-encryption: AES256`. Чтобы скачать, отправь `{key}` в `/presign-download` и забери `downloadUrl`.

Ключ: `{avatars|media|voice}/{uid}/{имя файла}`. Скачивание поддерживает `Range`.

`/media/migrate-sse`: `prefix, continuationToken?`; ответ `prefix, scanned, migratedCount, alreadyEncryptedCount, failed, continuationToken, done`.

## Realtime

Новые сообщения прилетают по WebSocket на `GET /ws`. Заголовок авторизации тот же, клиент пингует раз в 45 секунд.

```json
{"type": "message", "chatId": "…", "messageId": "…", "cloudIv": "…", "payload": {}}
```

## Пуши и звонки

| Путь | Тело |
|---|---|
| `/notify` | `chatId, senderId, receiverUid, token, senderName, text, silent, kind?, messageId?` |
| `/notify-chat` | `chatId, text, silent, messageId?` |
| `/call` | `token, callId, callerId, callType` (`AUDIO`/`VIDEO`) |

Сигналинг WebRTC идёт через Firestore: `callerId, receiverId, state, type, createdAt, offer, answer` и подколлекции `candidates_caller`, `candidates_receiver`.

## Аккаунт

| Путь | Тело | Ответ |
|---|---|---|
| `/account-token/issue` | `deviceId` | `token` |
| `/account-token/exchange` (без Bearer) | `uid, deviceId, token` | `customToken, newToken` |
| `/account-token/revoke` (без Bearer) | `uid, deviceId, token` | - |
| `/session/geo` | `deviceId` | - |
| `/phone/status` | `{}` | `required, complete, smsRequired` |
| `/phone/set` | `phone` | - |
| `/phone/claim` | `{}` | - |
| `/me/access` | `{}` | `uid, role, isTestAccount, permissions` |
| `/profile/customization` | `nameColor?, avatarFrame?` | - |

## Юзернеймы, каналы, группы

| Путь | Тело |
|---|---|
| `/username/register-main`, `/username/release-main`, `/username/change-main` | `username` |
| `/username/change-channel` | `chatId, username, isPublic` |
| `/group/member-tag` | `chatId, memberUid, tag` |
| `/channel/tag/set` | `chatId, name, label, style` |
| `/channel/tag/claim` | `chatId` |
| `/channel/tag/release` | `chatId?` |
| `/channel/poll/vote` | `chatId, postId, option` |
| `/channel/discussion/set` | `chatId, groupId` |
| `/channel/comments/settings` | `chatId, enabled` |
| `/channel/comments/list` | `chatId, postId, before?, rootId?` |
| `/channel/comments/{add,edit,delete,react}` | `chatId, postId, commentId, text?, replyToId?, emoji?` |
| `/channel/manage` | `chatId, action` (`state`, `slowmode`, `restrict`, `unrestrict`), `seconds?, targetUid?` |

## Магазин и подписка

| Путь | Тело | Ответ |
|---|---|---|
| `/shop/buy` | `itemId` | `itemId, spent, newBalance` |
| `/shop/daily-deals` | `{}` | `items[{itemId, discountPercent}]` |
| `/shop/ad-reward` | `requestId` | `newBalance, adsWatchedToday, adsResetAtMillis, duplicate` |
| `/promo/redeem` | `code` | `type, credited, newBalance` |
| `/shop/notmayas/plans` | `{}` | `plans[{planId, months, price}]` |
| `/shop/notmayas/subscribe` | `planId, requestId` | `planId, spent, newBalance, startsAt, expiresAt, alreadyProcessed` |
| `/shop/notmayas/status` | `{}` | `active, expiresAt, planId, additionalUsernames, maxAdditionalUsernames, balance` |
| `/shop/notmayas/usernames/check` | `username` | `available` |
| `/shop/notmayas/usernames/reserve`, `/shop/notmayas/usernames/release` | `username` | `usernames` |

## Steam

| Путь | Тело | Ответ |
|---|---|---|
| `/steam/link-start` | `{}` | `url` |
| `/steam/status` | `{}` | `linked, showGame, steamIdSuffix, configured` |
| `/steam/settings` | `showGame` | - |
| `/steam/unlink` | `{}` | - |
| `/steam/stats` | `{}` | `personaName, avatarUrl, recentGames` |
| `/steam/current-game` | `uid` | `playing, gameName` |

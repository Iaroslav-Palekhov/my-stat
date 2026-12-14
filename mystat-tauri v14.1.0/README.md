# mystat (Rust + Tauri)

Десктопная версия журнала студента Top Academy: тот же функционал, что в Android-приложении
`mystat-android`, но на Rust + Tauri 2 и обычных HTML/CSS/JS — без npm, сборщиков и фреймворков.

## Что внутри

| Раздел | Что делает |
|---|---|
| Вход | Логин и пароль, автологин сохранёнными данными, повторный вход при истёкшей сессии |
| Главная | Расписание на выбранный день, кнопки «Вчера / Сегодня / Завтра» |
| Посещаемость | История посещений и оценок за работу на паре |
| Экзамены | Сверху будущие (с бейджем «скоро»), снизу прошедшие с оценками и файлами |
| Отзывы | Отзывы о студенте |
| Профиль | ФИО, контакты, заполненность профиля, фото, выход из аккаунта |
| Домашние задания | Список по статусу, пагинация, детали, отправка и правка решения с файлом |
| Маркет | Витрина за топкоины и покупка товара |
| Настройки | Версия и сборка (копирование техинформации), поддержка в Telegram, репозиторий GitHub |

## Архитектура

```
mystat-tauri/
├── ui/                      # фронтенд: статические файлы, никакой сборки не требуется
│   ├── index.html           # разметка всех экранов + svg-иконки
│   ├── styles.css           # тёмная тема (палитра как в Android-версии)
│   └── app.js               # состояние экранов, рендер, вызовы Rust-команд
└── src-tauri/
    ├── Cargo.toml
    ├── tauri.conf.json      # окно, frontendDist = ../ui, иконки
    ├── capabilities/        # права окна (только core:default)
    ├── icons/               # иконки для Linux/Windows, включая icon.ico
    └── src/
        ├── main.rs          # запуск
        ├── lib.rs           # состояние приложения + список команд
        ├── api.rs           # HTTP-слой к журналу (reqwest)
        ├── commands.rs      # Tauri-команды для фронтенда
        ├── models.rs        # структуры обмена с API
        └── prefs.rs         # файл сессии (аналог SharedPreferences)
```

Ключевое решение: **запросы к API уходят из Rust, а не из JS.** Из webview нельзя выставить
`User-Agent` и `Referer` (браузер их запрещает), плюс прямой `fetch` к `msapi.top-academy.ru`
упёрся бы в CORS. Поэтому фронтенд вызывает команды, а `api.rs` повторяет поведение
Android-версии: те же заголовки, тот же `Authorization: Bearer <токен>`, тот же автологин
при 401, те же тексты ошибок.

Токен и логин с паролем лежат в `prefs.json` в каталоге данных приложения:
Linux — `~/.local/share/ru.senpaisoft.mystat/`, Windows — `%APPDATA%\ru.senpaisoft.mystat\`.
Формат и набор ключей совпадают с `AppPrefs` из Android-версии. На Unix файлу ставится режим 0600.

## Сборка и запуск

Нужен только Rust (stable) и системные библиотеки webview — Node.js не требуется.

### Linux (Ubuntu/Debian)

```bash
sudo apt install libwebkit2gtk-4.1-dev build-essential curl wget file libxdo-dev libssl-dev libayatana-appindicator3-dev librsvg2-dev
```

```bash
cd src-tauri
cargo run             # запуск приложения
cargo build --release # релизный бинарник: target/release/mystat
```

### Windows

```powershell
# 1. Rust: https://rustup.rs (по умолчанию toolchain msvc)
# 2. WebView2 уже есть в Windows 10/11; для старых сборок — Evergreen Runtime от Microsoft
cd src-tauri
cargo build --release
```

`rustls` вместо OpenSSL выбран специально: на Windows не нужны ни OpenSSL, ни vcpkg,
ни переменные окружения — сборка «из коробки» на чистой машине.

### Установщики (deb/msi/nsis)

Полноценные пакеты собирает Tauri CLI:

```bash
cargo install tauri-cli --version "^2" --locked
cd src-tauri
cargo tauri build          # под текущую ОС: .deb/.AppImage на Linux, .msi/.exe на Windows
cargo tauri dev            # режим разработки с живой перезагрузкой фронтенда
```

Иконки уже в комплекте (`icons/icon.ico` — для Windows, PNG — для Linux).

## Отличия от Android-версии

* **Хранение** — JSON-файл вместо `SharedPreferences`; приложение десктопное, автологин работает так же.
* **Файлы решения** — файл читается в webview и уходит в Rust строкой base64 (IPC передаёт
  аргументы через JSON). Ограничение 8 МБ на файл — для конспектов и архивов с запасом.
* **Ссылки** — открываются в браузере по умолчанию (аналог `Intent.ACTION_VIEW`).
* **Настройки** — тот же экран: заглушка «раздел настроек находится в разработке», версия
  с копированием техинформации, поддержка в Telegram, репозиторий GitHub. `versionCode` в
  десктопной сборке не используется, версия берётся из `Cargo.toml` (14.1.0).
* Адаптеры и ViewModel-кэш Android-версии заменены объектом `state` в `app.js`: переход между
  разделами не дёргает API повторно, повторный запрос — только при смене параметра или по кнопке
  «Обновить».

## Проверка

```bash
cd src-tauri
cargo check            # быстрая проверка типов
cargo build            # сборка бинарника
```

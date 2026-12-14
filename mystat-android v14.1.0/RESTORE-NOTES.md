# mystat-android — журнал восстановления

Проект собран из `ITtopJournal-android-app-main final/` (рабочий каркас Gradle) + декомпиляция
свежего релиза APK (`topacademy_clean/`, jadx 1.5.7). Пакет переименован:
`ru.termux.topacademy` → `ru.senpaisoft.mystat`.

## Готово

### Этап 1 — модели (`model/`) ✅
Пакет `ru.senpaisoft.mystat.model`, 20 data-классов из `topacademy_clean/model/`,
разложенных по тем же файлам, что и в оригинале (`compiled from:` в метаданных jadx):

| Файл | Классы |
|---|---|
| `AttendanceItem.kt` | AttendanceItem |
| `AuthResponse.kt` | AuthResponse |
| `CreateHomeworkRequest.kt` | CreateHomeworkRequest, SaveEvaluationRequest, EvaluationHomeworkForm, EvaluationResponse |
| `HomeworkItem.kt` | HomeworkItem, HomeworkStudent, HomeworkComment |
| `MarketItem.kt` | MarketItem, Price |
| `Profile.kt` | Profile, Phone, Link |
| `Review.kt` | Review |
| `ScheduleItem.kt` | ScheduleItem |
| `UserInfo.kt` | UserInfo, Group, GamingPoint, Visibility |

Восстановление делалось по байткоду, а не по «на глаз»:
* nullable/не-nullable определялись по `Intrinsics.checkNotNullParameter` в конструкторах;
* аргументы по умолчанию — по наличию synthetic-конструктора с `DefaultConstructorMarker`
  (они были только у `CreateHomeworkRequest` и `EvaluationHomeworkForm`);
* `@SerializedName` в APK был только у `Review` (там Kotlin-имена camelCase, а JSON — snake_case);
  у остальных моделей имена свойств совпадают с ключами JSON, поэтому аннотации не нужны.

Имена свойств оставлены в snake_case как в оригинале — это же и есть ключи Gson, и на них
опирается весь остальной код (api/, Activity), который будет переноситься на этапах 2–3.

Попутно в новой копии проекта уже сделано (чтобы этапы 2–4 не переделывали дерево):
* `namespace` / `applicationId` = `ru.senpaisoft.mystat` (`app/build.gradle`);
* `rootProject.name = "mystat"` (`settings.gradle`);
* исходники перенесены в `app/src/main/java/ru/senpaisoft/mystat/`, тесты — в `ru/senpaisoft/mystat`;
* `package`/`import` во всех `.kt` переписаны на новый пакет.

### Этап 2 — сетевой слой (`api/`, `utils/`) ✅

Пакеты `ru.senpaisoft.mystat.api` и `ru.senpaisoft.mystat.utils` переписаны по декомпиляции
(15 классов из `topacademy_clean/api/` + `SharedPreferencesHelper`), сверено построчно
с `ApiClient.java`, `*Service.java`, `LoginRequest.java`, `MarketResponse.java`.

| Файл | Что внутри |
|---|---|
| `api/ApiClient.kt` | `object`, `BASE_URL`, `COMMON_HEADERS` (8 заголовков), `createHttpClient(List<Interceptor>)`, `provideRetrofit(prefs)`, `provideRetrofitWithoutToken()` |
| `api/AuthService.kt` | `LoginRequest` (application_key по умолчанию, `id_city: Any? = null`) + `login()` |
| `api/AttendanceService.kt` | `getAttendance()` |
| `api/HomeworkService.kt` | `getHomeworkList(page, status, type = 0, group_id)`, `submitHomework()` (multipart) |
| `api/MarketService.kt` | `getProducts(page = 1, type = 0)`, `purchaseProduct()`, `data class MarketResponse` |
| `api/ProfileService.kt` | `getProfile()` |
| `api/ReviewService.kt` | `getReviews()` |
| `api/ScheduleService.kt` | `getScheduleByDate(date_filter)` |
| `api/UserService.kt` | `getUserInfo()` |
| `utils/SharedPreferencesHelper.kt` | `AppPrefs`: access_token, username, password, current_group_id, student_id, full_name, `saveUserInfo()`, `clear()` |

Что изменилось по сравнению со старым проектом (по декомпиляции):
* **`provideRetrofitWithoutToken()`** — новый метод. В APK логин и повторный логин идут через
  него, поэтому `Authorization` там не отправляется вообще. В старом коде логин шёл через
  клиент с токеном (получался `Bearer null`).
* общие заголовки вынесены в карту `COMMON_HEADERS` и навешиваются одним местом;
* сборка `OkHttpClient` — отдельный `createHttpClient(interceptors)` (логирование первым,
  затем переданные интерсепторы — порядок как в байткоде);
* у `HomeworkService`/`MarketService` в интерфейсах остались default-аргументы (`type = 0`,
  `page = 1`) — в APK они компилируются в `DefaultImpls`; сигнатуры сохранены 1:1,
  чтобы вызовы с named-аргументами из Activity не менялись;
* убран неиспользуемый `import model.UserInfo` из `HomeworkService`;
* `LoginRequest.application_key` вынесен в приватную константу файла (значение то же);
* `SharedPreferencesHelper`: удалён закомментированный дубль класса из старого файла,
  ключи вынесены в `private companion object`, запись — через `androidx.core:core-ktx`
  `edit { }` (по-прежнему `apply()`, т.е. асинхронно). Имена свойств и ключи не менялись —
  иначе слетит автологин и `groupId` у уже установленных копий; чтение идёт от
  `context.applicationContext`, чтобы хелпер не держал Activity.

Проверка соответствия: список классов `api/` в APK снят из `classes*.dex` (`strings | grep`),
он ровно такой: ApiClient, AttendanceService, AuthService, HomeworkService, LoginRequest,
MarketResponse, MarketService, ProfileService, ReviewService, ScheduleService, UserService —
лишних сервисов, которые не попали в `topacademy_clean/`, нет.

**Хвост для этапа 3:** `LoginActivity` (логин и повторный логин) и `MainActivity.attemptReLogin()`
должны переключиться на `ApiClient.provideRetrofitWithoutToken()`, иначе новый метод
останется невостребованным и поведение будет отличаться от релиза.

### Этап 3 (часть 1) — маркет, корзина, отзывы ✅

Переписано по `topacademy_clean/{MarketActivity, MarketActivity$purchaseItem$1$1, MarketActivityKt,
MarketAdapter, Cart, CartItem, PurchaseRequest, ReviewsActivity}.java` и сверено построчно
со старым проектом (`ru/termux/topacademy/*`). Отличий в логике между старым кодом и релизом
не нашлось — это тот же код, но в APK он не обфусцирован, поэтому по метаданным
восстановлены точные имена полей и сигнатуры (`getProducts(page = 1, type = 0)`,
`purchaseProduct(PurchaseRequest)`, `getReviews()`).

| Файл | Что сделано |
|---|---|
| `model/Cart.kt` | `PurchaseRequest`, `Cart`, `CartItem` вынесены из `MarketActivity.kt` в `model/` (в APK жили в корневом пакете); поля/типы 1:1 — `notes: String? = null`, `cart_items: List<CartItem>`, `PurchaseRequest(cart)` |
| `api/MarketService.kt` | импорт `PurchaseRequest` переведён на `model/` |
| `MarketAdapter.kt` | отдельный файл; `RecyclerView.Adapter` + `updateItems()`/`notifyDataSetChanged()` → `ListAdapter` + `DiffUtil` (id как identity), вьюхи через `ItemMarketBinding`; логика цены («N Топкоинов» / «Цена не указана»), наличия и Glide-placeholder'ов сохранена |
| `MarketActivity.kt` | `ActivityMarketBinding`; `CoroutineScope(Dispatchers.IO).launch` → `lifecycleScope.launch` (+`withContext(Dispatchers.IO)` только на сетевой цикл), повторная загрузка отменяет предыдущую (`loadJob`), пагинация (`page` с 1, стоп на пустой странице, guard 100 страниц) и коды ошибок покупки (400/401/422/500/иначе) перенесены без изменений |
| `ReviewsActivity.kt` | `ActivityReviewsBinding` + `lifecycleScope`; порядок (`reversed()`), тексты карточек, пустое состояние, обработка 401 (`prefs.clear()` + `finish()`) сохранены; повторяющиеся TextView-обвязки вынесены в `labelView()` |
| `app/build.gradle` | включён `buildFeatures { viewBinding true }` |

Осознанно не менялось: тексты тостов/диалогов захардкожены, как в релизе (в `res/values/strings.xml`
этого APK их нет), отдельной разметки `item_review` в APK тоже нет, поэтому карточки отзывов
по-прежнему собираются кодом внутри `LinearLayout`.

**Сборка проверена**: `./gradlew :app:assembleDebug` → `BUILD SUCCESSFUL`,
APK `app/build/outputs/apk/debug/app-debug.apk`, `package ru.senpaisoft.mystat` (versionCode 10, 10.15).
На этой машине не было JDK (только JRE) и `local.properties` указывал на Windows-путь —
JDK 21 распакован в `~/jdk/jdk-21.0.13.1+2`, `sdk.dir` исправлен на `/home/iaroslav/Android/Sdk`.
Собирать так: `JAVA_HOME=~/jdk/jdk-21.0.13.1+2 ./gradlew assembleDebug`.

## Этап 4. Ресурсы из APK, findViewById, удаление ИИ/OCR, тёмная тема

Этап закрывает всё, что раньше стояло в «не сделано». Исходники декомпиляции не
перегонялись: ресурсы взяты из уже распакованного пакета (`decompiled_res/resources`),
код — из `topacademy_clean/`.

**Пакет и сборка.** `namespace`/`applicationId` = `ru.senpaisoft.mystat`, дерево
`java/ru/senpaisoft/mystat/`, `build.gradle` версии `13` / `13.03` (версия релизного APK).
ViewBinding полностью выключен (`buildFeatures` удалён из `app/build.gradle`), все экраны
работают через `findViewById` — как в релизе, где байндинга нет.

**Что переписано по декомпилированному коду:**

| Файл | Что сделано |
|---|---|
| `MarketAdapter.kt` | `RecyclerView.Adapter` + `updateItems()`, вьюхи через `findViewById`, логика цены/наличия/Glide сохранена |
| `MarketActivity.kt` | `findViewById`, пагинация по `page`, `MAX_PAGES = 100`, коды ошибок 400/401/422/500, тексты без эмодзи |
| `ReviewsActivity.kt` | `findViewById`, карточки собираются кодом в `LinearLayout`, 401 → `prefs.clear()` + `finish()` |
| `LoginActivity.kt` | вход и авто-вход через `ApiClient.provideRetrofitWithoutToken()` (релиз логинится без Bearer), `findViewById` до ветки авто-входа |
| `MainActivity.kt` | `findViewById`, `attemptReLogin()` через `provideRetrofitWithoutToken()`, карточки-плитки, drawer |
| `AttendanceActivity.kt` | `findViewById`, сортировка по дате (свежие сверху), цветовые метки статусов |
| `ProfileActivity.kt` | `findViewById`, полоса заполнения профиля, `lifecycleScope` |
| `HomeworkActivity.kt` | `findViewById`, `ImageButton buttonBack`, спиннер статусов (`Проверенные/Непроверенные/Не сданные/Просроченные` → 1/2/3/0), пагинация по 6 записей, `showSubmitHomeworkDialog`/`showEditSolutionDialog`/`showHomeworkDetailsDialog`, ручная отправка multipart (`id`, `file`, `answerText`, `spentTimeHour`, `spentTimeMin`) |

**Удалено безвозвратно:** `solveWithAiAndSubmit`, `showAiSubmitDialog`, `extractTextFromImage`,
`extractTextFromDocxWithOCR`, `extractTextFromPdfWithOCR`, `extractReadable`, `callYandexAi`,
`parseYandexResponse`, `buildDocx`, `submitDocxFile`, `extractFilenameFromCd`, константы
`YANDEX_API_KEY`/`YANDEX_ASSISTANT_ID`/`YANDEX_API_URL`, пункт «Сделать с AI и сдать» в
диалоге выбора действия. Из `app/build.gradle` не добавлялись и не нужны ML Kit /
text-recognition / HTTP-клиент ИИ: `grep -i "mlkit|ocr|yandex"` по `app/` пуст, в APK
`strings classes.dex` тоже пусто. Осталась только ручная загрузка файла решения.

**Ресурсы и оформление.** Из распакованного APK перенесены векторные иконки
(`ic_attendance`, `ic_book`, `ic_calendar`, `ic_inbox`, `ic_menu_white`, `ic_note`, `ic_profile`,
`ic_star`, `ic_store`, `ic_teacher`, `ic_attach`, `ic_clock`, `ic_file`, `ic_home`, `ic_logout`,
`ic_settings`, `ic_arrow_back`). Разметки переписаны вручную под строгий тёмный стиль:

* фон `@color/bg #0E1017`, карточки `@color/surface #161923` / `@color/surface_alt #12141C`,
  границы `@color/border #252A3A`, акценты `@color/accent #9B87F5` и `@color/accent_deep #7E69AB`,
  текст `@color/text_primary #F1F3F9`, вторичный `@color/text_secondary #949AB1`,
  ошибки `@color/danger #B5546A`;
* все цвета вынесены в `values/colors.xml`, в XML и `GradientDrawable` — только ссылки на них;
* `values-night/` удалён (приложение всегда тёмное), тема одна: `Base.Theme.Mystat` /
  `Theme.Mystat` (parent `Theme.Material3.Dark.NoActionBar`), в манифесте `android:theme="@style/Theme.Mystat"`;
* `MainActivity` — `MaterialToolbar` + `DrawerLayout`, меню `navigation_menu`, шапка `nav_header.xml`;
* карточки: `card_bg`, `homework_item_bg`, `review_card_background`, `avatar_bg`, кнопки
  `button_bg` / `button_outline` / `button_danger` / `button_submit`, поля ввода
  `edit_text_bg` / `edit_text_bg_focused` / `edit_text_selector`, плашка файла `filename_bg`;
* `res/values/strings.xml` → `app_name = mystat`; ни в одном `.kt`, тосте, диалоге или ресурсе
  нет эмодзи и смайликов (проверено скриптом по диапазонам Unicode).

**Манифест.** `INTERNET`, `ACCESS_NETWORK_STATE`; `LoginActivity` — launcher,
`MainActivity` — `singleTop`, остальные экраны (`AttendanceActivity`, `ProfileActivity`,
`ReviewsActivity`, `MarketActivity`, `HomeworkActivity`) — обычные `exported="false"`.

**Проверка.** `JAVA_HOME=~/jdk/jdk-21.0.13.1+2 ./gradlew clean :app:assembleDebug` →
`BUILD SUCCESSFUL` (только предупреждения о `ProgressDialog`/`startActivityForResult` —
устаревшие, но рабочие API, оставлены как в релизе).
`aapt2 dump badging app-debug.apk`:
`package ru.senpaisoft.mystat`, `versionCode 13`, `versionName 13.03`, `minSdk 24`,
`targetSdk 36`, `application-label: mystat`. В APK нет `databinding`, нет ML Kit,
`style/Theme.Mystat` на месте.

## Что осталось за рамками

* Отправка решения реализована как в релизе: multipart-запрос `homework/operations/create`,
  поля `id`/`file`/`answerText`/`spentTimeHour`/`spentTimeMin`. Автопроверки ответа на
  клиенте нет — оценку ставит преподаватель.
* `ProgressDialog` и `startActivityForResult` можно перевести на `AlertDialog` и
  Activity Result API, но это изменит поведение относительно релиза, поэтому не трогалось.
* Подписи релизного ключа в проекте нет: debug-сборка подписана debug-ключом,
  для установки поверх магазинной версии нужен свой keystore.

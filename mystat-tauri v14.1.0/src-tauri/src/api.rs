//! HTTP-слой: один `reqwest`-клиент на всё приложение.
//!
//! Повторяет поведение Android-версии (`api/ApiClient.kt` + `api/*Service.kt`):
//!  * те же «браузерные» заголовки (User-Agent, Accept, Referer, Sec-*), что отправляет
//!    веб-клиент журнала, — из webview такие заголовки выставить нельзя, поэтому запросы
//!    идут из Rust, а не из JS;
//!  * `Authorization: Bearer <токен>` из файла сессии (`Bearer null`, если токена нет, —
//!    ровно как в Android-версии);
//!  * при 401 запрос повторяется один раз после автологина сохранёнными логином и паролем
//!    (в Android это делал `MainActivity.attemptReLogin`);
//!  * 401, 500 и прочие коды превращаются в структурированную ошибку для фронтенда.

use std::path::PathBuf;
use std::sync::{Mutex, MutexGuard};

use reqwest::header::{HeaderMap, HeaderValue, ACCEPT, ACCEPT_LANGUAGE, REFERER};
use reqwest::multipart::{Form, Part};
use reqwest::{Client, Response, StatusCode};
use serde::de::DeserializeOwned;
use serde::Serialize;

use crate::models::*;
use crate::prefs::Prefs;

/// База API журнала — та же, что `ApiClient.BASE_URL` в Android-версии.
pub const BASE_URL: &str = "https://msapi.top-academy.ru/api/v2/";

const USER_AGENT: &str =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:142.0) Gecko/20100101 Firefox/142.0";

/// Защита от бесконечного листания витрины, если сервер всегда отдаёт непустую страницу.
const MARKET_MAX_PAGES: i64 = 100;

/// Группа-заглушка: ровно то же значение, что в `HomeworkActivity`.
const FALLBACK_GROUP_ID: i64 = 12;

/// Ошибка для фронтенда: `kind` — машинный признак, `message` — текст для пользователя.
#[derive(Debug, Serialize)]
pub struct ApiError {
    pub kind: &'static str,
    pub status: Option<u16>,
    pub message: String,
}

impl ApiError {
    fn network(message: String) -> Self {
        Self { kind: "network", status: None, message }
    }

    fn storage(message: String) -> Self {
        Self { kind: "storage", status: None, message }
    }

    fn parse(message: String) -> Self {
        Self { kind: "parse", status: None, message }
    }

    fn from_status(status: StatusCode) -> Self {
        let (kind, message) = match status.as_u16() {
            401 => ("unauthorized", "Сессия истекла. Войдите снова.".to_string()),
            500 => ("http", "Сервер недоступен.".to_string()),
            code => ("http", format!("Ошибка сервера: {code}")),
        };
        Self { kind, status: Some(status.as_u16()), message }
    }
}

/// Общее состояние приложения, которое Tauri отдаёт командам.
pub struct AppState {
    http: Client,
    prefs_path: PathBuf,
    prefs: Mutex<Prefs>,
}

impl AppState {
    pub fn new(prefs_path: PathBuf) -> Result<Self, String> {
        let prefs = Prefs::load(&prefs_path);
        let http = Client::builder()
            .default_headers(common_headers())
            .build()
            .map_err(|e| format!("Не удалось создать HTTP-клиент: {e}"))?;

        Ok(Self { http, prefs_path, prefs: Mutex::new(prefs) })
    }

    /// Блокировка настроек, устойчивая к «отравленному» мьютексу.
    pub fn prefs(&self) -> MutexGuard<'_, Prefs> {
        self.prefs.lock().unwrap_or_else(|e| e.into_inner())
    }

    // ---------- сессия ----------

    pub fn session_status(&self) -> SessionStatus {
        let prefs = self.prefs();
        SessionStatus {
            logged_in: prefs.access_token.as_deref().is_some_and(|t| !t.is_empty()),
            username: prefs.username.clone(),
            full_name: prefs.full_name.clone(),
        }
    }

    /// Логин по паре логин/пароль: токен и данные для автологина сохраняются в файл сессии.
    pub async fn login(&self, username: &str, password: &str) -> Result<SessionStatus, ApiError> {
        let token = self.request_token(username, password).await?;

        {
            let mut prefs = self.prefs();
            prefs.access_token = Some(token);
            prefs.username = Some(username.to_string());
            prefs.password = Some(password.to_string());
            prefs.save(&self.prefs_path).map_err(ApiError::storage)?;
        }

        Ok(self.session_status())
    }

    /// Автологин сохранёнными данными (кнопка/поведение `EXTRA_AUTO_LOGIN`).
    pub async fn auto_login(&self) -> Result<SessionStatus, ApiError> {
        let (username, password) = {
            let prefs = self.prefs();
            (prefs.username.clone(), prefs.password.clone())
        };

        match (username, password) {
            (Some(username), Some(password)) if !username.is_empty() => {
                self.login(&username, &password).await
            }
            _ => Err(ApiError {
                kind: "unauthorized",
                status: Some(401),
                message: "Нет сохранённых данных для входа.".to_string(),
            }),
        }
    }

    /// Выход из аккаунта: токен и данные студента стираются, логин/пароль остаются
    /// для автологина — как `MainActivity.performLogout`.
    pub fn logout(&self) -> Result<SessionStatus, ApiError> {
        let (username, password) = {
            let prefs = self.prefs();
            (prefs.username.clone(), prefs.password.clone())
        };

        {
            let mut prefs = self.prefs();
            *prefs = Prefs { username, password, ..Prefs::default() };
            prefs.save(&self.prefs_path).map_err(ApiError::storage)?;
        }

        Ok(self.session_status())
    }

    /// Повторный логин при 401: тем же запросом без токена, что и на экране входа.
    async fn re_login(&self) -> Result<(), ApiError> {
        let (username, password) = {
            let prefs = self.prefs();
            (prefs.username.clone(), prefs.password.clone())
        };

        let (Some(username), Some(password)) = (username, password) else {
            return Err(ApiError::from_status(StatusCode::UNAUTHORIZED));
        };

        let token = self.request_token(&username, &password).await?;

        {
            let mut prefs = self.prefs();
            prefs.access_token = Some(token);
            prefs.save(&self.prefs_path).map_err(ApiError::storage)?;
        }

        Ok(())
    }

    /// `POST auth/login` клиентом **без** токена — как `provideRetrofitWithoutToken`.
    async fn request_token(&self, username: &str, password: &str) -> Result<String, ApiError> {
        let url = format!("{BASE_URL}auth/login");
        let body = LoginRequest {
            application_key: APPLICATION_KEY,
            id_city: None,
            username: username.to_string(),
            password: password.to_string(),
        };

        let response = self
            .http
            .post(&url)
            .json(&body)
            .send()
            .await
            .map_err(|e| ApiError::network(format!("Ошибка сети: {e}")))?;

        let status = response.status();
        log_request("POST", &url, status);

        if status == StatusCode::UNAUTHORIZED {
            return Err(ApiError {
                kind: "unauthorized",
                status: Some(401),
                message: "Неверный логин или пароль.".to_string(),
            });
        }

        if !status.is_success() {
            return Err(ApiError::from_status(status));
        }

        let auth: AuthResponse = Self::parse_json(response).await?;
        if auth.access_token.trim().is_empty() {
            return Err(ApiError::parse("Сервер не вернул токен.".to_string()));
        }

        Ok(auth.access_token)
    }

    // ---------- данные ----------

    /// `settings/user-info`: заодно обновляет группу, id студента и ФИО в файле сессии.
    pub async fn get_user_info(&self) -> Result<UserInfo, ApiError> {
        let info: UserInfo = self.get_json("settings/user-info", &[]).await?;

        {
            let mut prefs = self.prefs();
            prefs.current_group_id = info.current_group_id;
            prefs.student_id = info.student_id;
            if !info.full_name.is_empty() {
                prefs.full_name = info.full_name.clone();
            }
            prefs.save(&self.prefs_path).map_err(ApiError::storage)?;
        }

        Ok(info)
    }

    /// `schedule/operations/get-by-date?date_filter=yyyy-MM-dd`.
    pub async fn get_schedule(&self, date: &str) -> Result<Vec<ScheduleItem>, ApiError> {
        self.get_list("schedule/operations/get-by-date", &[("date_filter", date.to_string())])
            .await
    }

    /// `progress/operations/student-visits`.
    pub async fn get_attendance(&self) -> Result<Vec<AttendanceItem>, ApiError> {
        self.get_list("progress/operations/student-visits", &[]).await
    }

    /// `dashboard/info/future-exams`.
    pub async fn get_future_exams(&self) -> Result<Vec<FutureExam>, ApiError> {
        self.get_list("dashboard/info/future-exams", &[]).await
    }

    /// `progress/operations/student-exams`.
    pub async fn get_student_exams(&self) -> Result<Vec<StudentExam>, ApiError> {
        self.get_list("progress/operations/student-exams", &[]).await
    }

    /// `reviews/index/list`.
    pub async fn get_reviews(&self) -> Result<Vec<Review>, ApiError> {
        self.get_list("reviews/index/list", &[]).await
    }

    /// `profile/operations/settings`.
    pub async fn get_profile(&self) -> Result<Profile, ApiError> {
        self.get_json("profile/operations/settings", &[]).await
    }

    /// `homework/operations/list`: если группа ещё неизвестна, сначала запрашивает user-info
    /// (так же, как `HomeworkActivity.loadUserInfoAndThenHomework`).
    pub async fn get_homework(&self, page: i64, status: i64) -> Result<Vec<HomeworkItem>, ApiError> {
        let mut group_id = self.prefs().current_group_id;

        if group_id == 0 {
            if let Ok(info) = self.get_user_info().await {
                group_id = info.current_group_id;
            }
        }

        if group_id == 0 {
            group_id = FALLBACK_GROUP_ID;
        }

        self.get_list(
            "homework/operations/list",
            &[
                ("page", page.to_string()),
                ("status", status.to_string()),
                ("type", "0".to_string()),
                ("group_id", group_id.to_string()),
            ],
        )
        .await
    }

    /// `POST homework/operations/create` — `multipart/form-data` с необязательным файлом.
    pub async fn submit_homework(
        &self,
        id: i64,
        answer: Option<String>,
        spent_hour: Option<i64>,
        spent_min: Option<i64>,
        file: Option<(String, Vec<u8>)>,
    ) -> Result<HomeworkStudent, ApiError> {
        let url = format!("{BASE_URL}homework/operations/create");

        let build_form = || {
            let mut form = Form::new().text("id", id.to_string());

            if let Some(text) = answer.clone() {
                form = form.text("answerText", text);
            }
            if let Some(hours) = spent_hour {
                form = form.text("spentTimeHour", hours.to_string());
            }
            if let Some(minutes) = spent_min {
                form = form.text("spentTimeMin", minutes.to_string());
            }
            if let Some((name, bytes)) = file.clone() {
                // MIME-литерал валиден всегда, поэтому expect здесь безопасен.
                let part = Part::bytes(bytes)
                    .file_name(name)
                    .mime_str("application/octet-stream")
                    .expect("application/octet-stream — валидный MIME-тип");
                form = form.part("file", part);
            }

            form
        };

        let response = self.execute(|| self.http.post(&url).multipart(build_form()), true).await?;
        Self::parse_json(response).await
    }

    /// Витрина маркета: листает страницы, пока сервер отдаёт непустые (как `MarketActivity`).
    pub async fn get_market_products(&self) -> Result<MarketSnapshot, ApiError> {
        let url = format!("{BASE_URL}market/customer/product/list");
        let mut items: Vec<MarketItem> = Vec::new();
        let mut error_code: Option<u16> = None;
        let mut page: i64 = 1;

        while page <= MARKET_MAX_PAGES {
            let response = self
                .execute(
                    || {
                        self.http.get(&url).query(&[
                            ("page", page.to_string()),
                            ("type", "0".to_string()),
                        ])
                    },
                    true,
                )
                .await?;

            let status = response.status();
            if !status.is_success() {
                error_code = Some(status.as_u16());
                break;
            }

            let payload: Option<MarketResponse> = Self::parse_json(response).await?;
            let products = payload.map(|p| p.products_list).unwrap_or_default();
            if products.is_empty() {
                break;
            }

            items.extend(products);
            page += 1;
        }

        Ok(MarketSnapshot { items, error_code })
    }

    /// `POST market/customer/order/create` — покупка одной позиции.
    pub async fn purchase_product(&self, id: i64) -> Result<(), ApiError> {
        let url = format!("{BASE_URL}market/customer/order/create");
        let body = PurchaseRequest { cart: Cart { notes: None, cart_items: vec![CartItem { id, count: 1 }] } };

        let response = self.execute(|| self.http.post(&url).json(&body), true).await?;
        let status = response.status();

        if status.is_success() {
            return Ok(());
        }

        // 422 — «недостаточно топкоинов»: сообщение важнее кода, поэтому переводим отдельно.
        Err(match status.as_u16() {
            422 => ApiError {
                kind: "http",
                status: Some(422),
                message: "Недостаточно топкоинов.".to_string(),
            },
            400 => ApiError {
                kind: "http",
                status: Some(400),
                message: "Неверный формат запроса. Обратитесь к разработчику.".to_string(),
            },
            _ => ApiError::from_status(status),
        })
    }

    // ---------- внутренние помощники ----------

    /// Выполняет запрос; при 401 один раз пробует автологин и повторяет запрос.
    async fn execute<F>(&self, build: F, with_token: bool) -> Result<Response, ApiError>
    where
        F: Fn() -> reqwest::RequestBuilder,
    {
        let response = self.send(build(), with_token).await?;

        if response.status() == StatusCode::UNAUTHORIZED && with_token && self.re_login().await.is_ok()
        {
            return self.send(build(), true).await;
        }

        Ok(response)
    }

    async fn send(
        &self,
        request: reqwest::RequestBuilder,
        with_token: bool,
    ) -> Result<Response, ApiError> {
        let request = if with_token {
            let token = self.prefs().access_token.clone().unwrap_or_default();
            let token = if token.is_empty() { "null".to_string() } else { token };
            request.header("Authorization", format!("Bearer {token}"))
        } else {
            request
        };

        let response = request
            .send()
            .await
            .map_err(|e| ApiError::network(format!("Ошибка сети: {e}")))?;

        log_request("GET", response.url().as_str(), response.status());
        Ok(response)
    }

    async fn get_json<T: DeserializeOwned>(
        &self,
        path: &str,
        query: &[(&str, String)],
    ) -> Result<T, ApiError> {
        let url = format!("{BASE_URL}{path}");
        let response = self.execute(|| self.http.get(&url).query(query), true).await?;
        Self::parse_json(response).await
    }

    /// Списочные ручки журнала умеют отдать `null` вместо пустого массива — учитываем это.
    async fn get_list<T: DeserializeOwned>(
        &self,
        path: &str,
        query: &[(&str, String)],
    ) -> Result<Vec<T>, ApiError> {
        let value: Option<Vec<T>> = self.get_json(path, query).await?;
        Ok(value.unwrap_or_default())
    }

    async fn parse_json<T: DeserializeOwned>(response: Response) -> Result<T, ApiError> {
        let status = response.status();
        if !status.is_success() {
            return Err(ApiError::from_status(status));
        }

        let raw = response
            .text()
            .await
            .map_err(|e| ApiError::network(format!("Не удалось прочитать ответ: {e}")))?;

        serde_json::from_str(&raw).map_err(|e| {
            // В debug-сборке показываем кусок ответа: без него непонятно, какое поле сломалось.
            #[cfg(debug_assertions)]
            eprintln!("[mystat] не разобранный ответ: {}", raw.chars().take(600).collect::<String>());

            ApiError::parse(format!("Некорректный ответ сервера: {e}"))
        })
    }
}

/// Те же заголовки, что навешивал `ApiClient.COMMON_HEADERS` в Android-версии.
fn common_headers() -> HeaderMap {
    let mut headers = HeaderMap::new();
    headers.insert("User-Agent", HeaderValue::from_static(USER_AGENT));
    headers.insert(ACCEPT, HeaderValue::from_static("application/json, text/plain, */*"));
    headers.insert(ACCEPT_LANGUAGE, HeaderValue::from_static("ru_RU, ru"));
    headers.insert(REFERER, HeaderValue::from_static("https://journal.top-academy.ru/"));
    headers.insert("Sec-GPC", HeaderValue::from_static("1"));
    headers.insert("Sec-Fetch-Dest", HeaderValue::from_static("empty"));
    headers.insert("Sec-Fetch-Mode", HeaderValue::from_static("cors"));
    headers.insert("Sec-Fetch-Site", HeaderValue::from_static("same-site"));
    headers
}

/// В debug-сборке пишет строку о каждом запросе — замена `HttpLoggingInterceptor`.
fn log_request(method: &str, url: &str, status: StatusCode) {
    #[cfg(debug_assertions)]
    eprintln!("[mystat] {method} {url} -> {status}");
    #[cfg(not(debug_assertions))]
    {
        let _ = (method, url, status);
    }
}

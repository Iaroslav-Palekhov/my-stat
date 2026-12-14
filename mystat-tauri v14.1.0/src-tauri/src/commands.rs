//! Tauri-команды — единственная точка входа для фронтенда.
//!
//! Все запросы к журналу идут отсюда: из webview нельзя выставить ни `User-Agent`,
//! ни `Referer`, да и CORS-политика браузера не пустила бы прямой `fetch` к API.

use base64::engine::general_purpose::STANDARD;
use base64::Engine;
use tauri::State;

use crate::api::{ApiError, AppState};
use crate::models::*;

/// Любая команда возвращает либо данные, либо структурированную ошибку.
type ApiResult<T> = Result<T, ApiError>;

// ---------- сессия ----------

/// Что показывать при запуске: экран входа или приложение.
#[tauri::command]
pub fn session_status(state: State<'_, AppState>) -> SessionStatus {
    state.session_status()
}

/// Вход по логину и паролю; данные для автологина сохраняются в файл сессии.
#[tauri::command]
pub async fn login(
    state: State<'_, AppState>,
    username: String,
    password: String,
) -> ApiResult<SessionStatus> {
    state.login(&username, &password).await
}

/// Вход сохранёнными данными (кнопка «Продолжить как …»).
#[tauri::command]
pub async fn auto_login(state: State<'_, AppState>) -> ApiResult<SessionStatus> {
    state.auto_login().await
}

/// Выход из аккаунта: стирает токен и данные студента, логин с паролем оставляет.
#[tauri::command]
pub fn logout(state: State<'_, AppState>) -> ApiResult<SessionStatus> {
    state.logout()
}

// ---------- данные ----------

#[tauri::command]
pub async fn get_user_info(state: State<'_, AppState>) -> ApiResult<UserInfo> {
    state.get_user_info().await
}

/// Расписание на день; `date` — строка `yyyy-MM-dd`.
#[tauri::command]
pub async fn get_schedule(state: State<'_, AppState>, date: String) -> ApiResult<Vec<ScheduleItem>> {
    state.get_schedule(&date).await
}

#[tauri::command]
pub async fn get_attendance(state: State<'_, AppState>) -> ApiResult<Vec<AttendanceItem>> {
    state.get_attendance().await
}

/// Будущие экзамены (`dashboard/info/future-exams`).
#[tauri::command]
pub async fn get_future_exams(state: State<'_, AppState>) -> ApiResult<Vec<FutureExam>> {
    state.get_future_exams().await
}

/// Прошедшие экзамены с оценками (`progress/operations/student-exams`).
#[tauri::command]
pub async fn get_past_exams(state: State<'_, AppState>) -> ApiResult<Vec<StudentExam>> {
    state.get_student_exams().await
}

#[tauri::command]
pub async fn get_reviews(state: State<'_, AppState>) -> ApiResult<Vec<Review>> {
    state.get_reviews().await
}

#[tauri::command]
pub async fn get_profile(state: State<'_, AppState>) -> ApiResult<Profile> {
    state.get_profile().await
}

/// Список домашних заданий: `status` — код фильтра (1/2/3/0), `page` — с 1.
#[tauri::command]
pub async fn get_homework(
    state: State<'_, AppState>,
    page: i64,
    status: i64,
) -> ApiResult<Vec<HomeworkItem>> {
    state.get_homework(page, status).await
}

/// Отправка решения: текст ответа, затраченное время и необязательный файл.
/// Файл приходит из фронтенда в base64 (`fileBase64`): IPC передаёт аргументы через JSON,
/// и строка вчетверо компактнее массива байт.
#[tauri::command]
pub async fn submit_homework(
    state: State<'_, AppState>,
    id: i64,
    answer: Option<String>,
    hours: Option<i64>,
    minutes: Option<i64>,
    file_name: Option<String>,
    file_base64: Option<String>,
) -> ApiResult<HomeworkStudent> {
    let file = match (file_name, file_base64) {
        (Some(name), Some(raw)) => {
            let bytes = STANDARD.decode(raw).map_err(|e| ApiError {
                kind: "input",
                status: None,
                message: format!("Файл решения повреждён: {e}"),
            })?;
            Some((name, bytes))
        }
        _ => None,
    };

    state.submit_homework(id, answer, hours, minutes, file).await
}

/// Витрина маркета целиком (все страницы) — как в `MarketActivity`.
#[tauri::command]
pub async fn get_market_products(state: State<'_, AppState>) -> ApiResult<MarketSnapshot> {
    state.get_market_products().await
}

/// Покупка товара за топкоины.
#[tauri::command]
pub async fn purchase_product(state: State<'_, AppState>, id: i64) -> ApiResult<()> {
    state.purchase_product(id).await
}

// ---------- системные действия ----------

/// Техническая информация для экрана «Настройки».
#[tauri::command]
pub fn app_info(app: tauri::AppHandle) -> AppInfo {
    let package = app.package_info();

    AppInfo {
        app_name: package.name.clone(),
        version: package.version.to_string(),
        identifier: app.config().identifier.clone(),
        os: std::env::consts::OS.to_string(),
        arch: std::env::consts::ARCH.to_string(),
    }
}

/// Открывает ссылку в системном браузере (аналог `Intent.ACTION_VIEW` в Android-версии).
#[tauri::command]
pub fn open_url(url: String) -> Result<(), ApiError> {
    if !url.starts_with("https://") && !url.starts_with("http://") {
        return Err(ApiError {
            kind: "shell",
            status: None,
            message: "Ссылку можно открыть только по http(s).".to_string(),
        });
    }

    open_in_browser(&url).map_err(|e| ApiError {
        kind: "shell",
        status: None,
        message: format!("Не удалось открыть ссылку: {e}"),
    })
}

/// Запуск браузера по умолчанию: своя реализация на каждую ОС, без внешних крейтов.
fn open_in_browser(url: &str) -> std::io::Result<()> {
    use std::process::Command;

    #[cfg(target_os = "windows")]
    let mut command = {
        use std::os::windows::process::CommandExt;
        // CREATE_NO_WINDOW: чтобы при запуске cmd не мигало консольное окно.
        const CREATE_NO_WINDOW: u32 = 0x0800_0000;
        let mut command = Command::new("cmd");
        command.args(["/C", "start", "", url]).creation_flags(CREATE_NO_WINDOW);
        command
    };

    #[cfg(target_os = "macos")]
    let mut command = {
        let mut command = Command::new("open");
        command.arg(url);
        command
    };

    #[cfg(all(unix, not(target_os = "macos")))]
    let mut command = {
        let mut command = Command::new("xdg-open");
        command.arg(url);
        command
    };

    command.spawn().map(|_| ())
}

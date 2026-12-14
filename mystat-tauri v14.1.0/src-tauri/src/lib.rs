//! Точка сбора приложения: состояние, команды и запуск окна.
//!
//! Логика разложена по модулям:
//!  * [`api`] — HTTP-слой к журналу (заголовки, автологин при 401, ошибки);
//!  * [`commands`] — Tauri-команды, которые вызывает фронтенд;
//!  * [`models`] — структуры обмена с API;
//!  * [`prefs`] — файл сессии (аналог `AppPreferences` из Android-версии).

mod api;
mod commands;
mod flex;
mod models;
mod prefs;

use std::path::PathBuf;

use tauri::Manager;

/// Запускает приложение `mystat`.
pub fn run() {
    tauri::Builder::default()
        .setup(|app| {
            // Файл сессии лежит в каталоге данных приложения:
            // Windows — %APPDATA%\ru.senpaisoft.mystat, Linux — ~/.local/share/ru.senpaisoft.mystat.
            let path = prefs_path(app.handle())?;
            let state = api::AppState::new(path).map_err(std::io::Error::other)?;
            app.manage(state);
            Ok(())
        })
        .invoke_handler(tauri::generate_handler![
            commands::session_status,
            commands::login,
            commands::auto_login,
            commands::logout,
            commands::get_user_info,
            commands::get_schedule,
            commands::get_attendance,
            commands::get_future_exams,
            commands::get_past_exams,
            commands::get_reviews,
            commands::get_profile,
            commands::get_homework,
            commands::submit_homework,
            commands::get_market_products,
            commands::purchase_product,
            commands::app_info,
            commands::open_url,
        ])
        .run(tauri::generate_context!())
        .expect("не удалось запустить приложение mystat");
}

/// Путь к файлу сессии внутри каталога данных приложения.
fn prefs_path(app: &tauri::AppHandle) -> Result<PathBuf, Box<dyn std::error::Error>> {
    let dir = app.path().app_data_dir()?;
    Ok(dir.join("prefs.json"))
}

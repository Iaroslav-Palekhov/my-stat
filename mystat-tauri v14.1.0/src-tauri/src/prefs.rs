//! Хранилище сессии — аналог `SharedPreferencesHelper` (`AppPrefs`) из Android-версии.
//!
//! Данные лежат в JSON-файле в каталоге данных приложения
//! (Windows: `%APPDATA%\ru.senpaisoft.mystat`, Linux: `~/.local/share/ru.senpaisoft.mystat`).
//! Набор ключей тот же, что в `AppPrefs`, поэтому автологин ведёт себя одинаково.
//!
//! ВАЖНО: токен и пароль хранятся в открытом виде — как и в Android-версии,
//! менять формат без миграции нельзя. На Unix файлу дополнительно ставится режим 0600.

use std::fs;
use std::path::Path;

use serde::{Deserialize, Serialize};

/// Сессия и данные студента, которые нужны остальным экранам.
#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct Prefs {
    /// Bearer-токен журнала; пусто, пока пользователь не вошёл.
    pub access_token: Option<String>,
    /// Логин, сохранённый для автологина.
    pub username: Option<String>,
    /// Пароль, сохранённый для автологина.
    pub password: Option<String>,
    /// id текущей группы студента; 0 — данные ещё не загружены.
    pub current_group_id: i64,
    /// id студента; 0 — данные ещё не загружены.
    pub student_id: i64,
    /// ФИО студента для шапки бокового меню.
    pub full_name: String,
}

impl Prefs {
    /// Читает файл настроек; при любой проблеме возвращает значения по умолчанию,
    /// поэтому битый файл не мешает запуску приложения.
    pub fn load(path: &Path) -> Self {
        fs::read_to_string(path)
            .ok()
            .and_then(|raw| serde_json::from_str(&raw).ok())
            .unwrap_or_default()
    }

    /// Атомарно (через временный файл) перезаписывает настройки.
    pub fn save(&self, path: &Path) -> Result<(), String> {
        if let Some(dir) = path.parent() {
            fs::create_dir_all(dir).map_err(|e| format!("Не удалось создать каталог данных: {e}"))?;
        }

        let raw = serde_json::to_vec_pretty(self).map_err(|e| e.to_string())?;
        let tmp = path.with_extension("json.tmp");
        fs::write(&tmp, raw).map_err(|e| format!("Не удалось сохранить настройки: {e}"))?;

        #[cfg(unix)]
        {
            use std::os::unix::fs::PermissionsExt;
            // В файле лежат токен и пароль — закрываем доступ остальным пользователям.
            let _ = fs::set_permissions(&tmp, fs::Permissions::from_mode(0o600));
        }

        fs::rename(&tmp, path).map_err(|e| format!("Не удалось сохранить настройки: {e}"))
    }
}

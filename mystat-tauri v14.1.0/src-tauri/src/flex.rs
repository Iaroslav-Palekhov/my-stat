//! Терпимое чтение скаляров и массивов из ответов журнала.
//!
//! Журнал отдаёт типы непоследовательно. Пример из жизни: `class_work_mark` («оценка за
//! работу на паре») приходит то строкой `"5"`, то числом `5`; `lesson` — то числом, то
//! строкой; вместо пустого списка может прийти `null`. Android-версия этого не замечала:
//! Gson приводит типы сам. `serde` так не умеет и падает с
//! `invalid type: integer 5, expected a string`, поэтому приводим значения вручную.
//!
//! Функции применяются через `#[serde(default, deserialize_with = "flex::…")]`.

use serde::de::Deserializer;
use serde::Deserialize;
use serde_json::Value;

/// Любой скаляр → строка: `5` → `"5"`, `true` → `"true"`, `null` → `None`.
pub fn opt_string<'de, D: Deserializer<'de>>(deserializer: D) -> Result<Option<String>, D::Error> {
    Ok(Option::<Value>::deserialize(deserializer)?.and_then(scalar_to_string))
}

/// Как [`opt_string`], но `null` превращается в пустую строку.
pub fn string<'de, D: Deserializer<'de>>(deserializer: D) -> Result<String, D::Error> {
    Ok(opt_string(deserializer)?.unwrap_or_default())
}

/// Любой скаляр → целое: `"3"` → `3`, `3.0` → `3`, `null` → `None`.
pub fn opt_i64<'de, D: Deserializer<'de>>(deserializer: D) -> Result<Option<i64>, D::Error> {
    Ok(Option::<Value>::deserialize(deserializer)?.and_then(scalar_to_i64))
}

/// Как [`opt_i64`], но `null` превращается в `0`.
pub fn i64<'de, D: Deserializer<'de>>(deserializer: D) -> Result<i64, D::Error> {
    Ok(opt_i64(deserializer)?.unwrap_or_default())
}

/// Флаг из `true`/`"true"`/`1`/`"1"`; `null` → `None`.
pub fn opt_bool<'de, D: Deserializer<'de>>(deserializer: D) -> Result<Option<bool>, D::Error> {
    Ok(Option::<Value>::deserialize(deserializer)?.and_then(scalar_to_bool))
}

/// Как [`opt_bool`], но `null` превращается в `false`.
pub fn bool<'de, D: Deserializer<'de>>(deserializer: D) -> Result<bool, D::Error> {
    Ok(opt_bool(deserializer)?.unwrap_or_default())
}

/// Массив, который сервер вправе прислать как `null`: тогда получается пустой список.
pub fn vec<'de, D, T>(deserializer: D) -> Result<Vec<T>, D::Error>
where
    D: Deserializer<'de>,
    T: Deserialize<'de>,
{
    Ok(Option::<Vec<T>>::deserialize(deserializer)?.unwrap_or_default())
}

fn scalar_to_string(value: Value) -> Option<String> {
    match value {
        Value::Null => None,
        Value::String(text) => Some(text),
        Value::Number(number) => Some(number.to_string()),
        Value::Bool(flag) => Some(flag.to_string()),
        Value::Array(_) | Value::Object(_) => None,
    }
}

fn scalar_to_i64(value: Value) -> Option<i64> {
    match value {
        Value::Number(number) => number
            .as_i64()
            .or_else(|| number.as_f64().map(|float| float as i64)),
        Value::String(text) => text
            .trim()
            .parse::<i64>()
            .ok()
            .or_else(|| text.trim().parse::<f64>().ok().map(|float| float as i64)),
        Value::Bool(flag) => Some(i64::from(flag)),
        _ => None,
    }
}

fn scalar_to_bool(value: Value) -> Option<bool> {
    match value {
        Value::Bool(flag) => Some(flag),
        Value::Number(number) => number.as_i64().map(|number| number != 0),
        Value::String(text) => match text.trim().to_ascii_lowercase().as_str() {
            "true" | "1" | "yes" | "да" => Some(true),
            "false" | "0" | "no" | "нет" => Some(false),
            _ => None,
        },
        _ => None,
    }
}

#[cfg(test)]
mod tests {
    use crate::models::{AttendanceItem, Profile, ScheduleItem};

    /// Реальный ответ журнала, из-за которого экран посещаемости падал:
    /// оценка пришла числом, а в модели она строка.
    #[test]
    fn mark_as_number_is_read_as_string() {
        let raw = r#"[{"date_visit":"2026-11-28","spec_name":"Сетевое программирование",
            "teacher_name":"Черномырдин","status_was":1,"class_work_mark":5}]"#;

        let items: Vec<AttendanceItem> = serde_json::from_str(raw).expect("ответ должен разобраться");
        assert_eq!(items[0].class_work_mark.as_deref(), Some("5"));
        assert_eq!(items[0].status_was, Some(1));
    }

    /// `lesson` в расписании приходит то числом, то строкой.
    #[test]
    fn lesson_as_string_is_read_as_number() {
        let raw = r#"[{"lesson":"3","started_at":"09:00","finished_at":"10:30",
            "subject_name":"Математика","teacher_name":"Иванов","room_name":"301"}]"#;

        let items: Vec<ScheduleItem> = serde_json::from_str(raw).expect("ответ должен разобраться");
        assert_eq!(items[0].lesson, Some(3));
    }

    /// `null` вместо массива и вместо строки не должен ломать разбор.
    #[test]
    fn nulls_become_defaults() {
        let raw = r#"{"ful_name":null,"email":"a@b.c","date_birth":null,"address":null,
            "study":null,"phones":null,"links":null,"fill_percentage":null,"photo_path":null}"#;

        let profile: Profile = serde_json::from_str(raw).expect("ответ должен разобраться");
        assert!(profile.phones.is_empty());
        assert!(profile.links.is_empty());
        assert_eq!(profile.fill_percentage, None);
        assert_eq!(profile.email.as_deref(), Some("a@b.c"));
    }
}

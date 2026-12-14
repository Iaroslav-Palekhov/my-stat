//! Модели обмена с API журнала `msapi.top-academy.ru`.
//!
//! Имена полей совпадают с JSON и с моделями Android-версии (`app/src/main/java/.../model`),
//! поэтому один и тот же код фронтенда читает те же ключи, что читала Kotlin-версия.
//!
//! Каждая структура ответа помечена `#[serde(default)]`, а скалярные поля читаются через
//! [`crate::flex`]: журнал вправе не прислать поле, отдать `null` вместо массива или
//! прийти разным типом (оценка числом вместо строки). Gson в Android-версии это прощал,
//! serde — нет, поэтому приведение типов сделано явно.

use serde::{Deserialize, Serialize};

use crate::flex;

/// Состояние сессии для фронтенда: показывать экран логина или приложение.
#[derive(Debug, Clone, Serialize)]
pub struct SessionStatus {
    pub logged_in: bool,
    pub username: Option<String>,
    pub full_name: String,
}

/// Техническая информация о приложении и системе (экран «Настройки»).
#[derive(Debug, Clone, Serialize)]
pub struct AppInfo {
    pub app_name: String,
    pub version: String,
    pub identifier: String,
    pub os: String,
    pub arch: String,
}

/// Ответ `POST auth/login`.
#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct AuthResponse {
    #[serde(deserialize_with = "flex::string")]
    pub access_token: String,
}

/// Публичный ключ веб-клиента журнала — тот же, что у Android-версии.
pub const APPLICATION_KEY: &str = "6a56a5df2667e65aab73ce76d1dd737f7d1faef9c52e8b8c55ac75f565d8e8a6";

/// Тело `POST auth/login`.
#[derive(Debug, Serialize)]
pub struct LoginRequest {
    pub application_key: &'static str,
    /// Android отправляет `null`, Gson такое поле просто выбрасывает — повторяем поведение.
    #[serde(skip_serializing_if = "Option::is_none")]
    pub id_city: Option<serde_json::Value>,
    pub username: String,
    pub password: String,
}

/// Данные студента из `settings/user-info`.
#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct UserInfo {
    #[serde(deserialize_with = "flex::i64")]
    pub current_group_id: i64,
    #[serde(deserialize_with = "flex::string")]
    pub full_name: String,
    #[serde(deserialize_with = "flex::i64")]
    pub student_id: i64,
    #[serde(deserialize_with = "flex::vec")]
    pub groups: Vec<Group>,
    #[serde(deserialize_with = "flex::string")]
    pub group_name: String,
    #[serde(deserialize_with = "flex::opt_string")]
    pub photo: Option<String>,
    #[serde(deserialize_with = "flex::opt_string")]
    pub birthday: Option<String>,
    #[serde(deserialize_with = "flex::i64")]
    pub age: i64,
    #[serde(deserialize_with = "flex::i64")]
    pub achievements_count: i64,
    #[serde(deserialize_with = "flex::string")]
    pub last_date_visit: String,
    #[serde(deserialize_with = "flex::string")]
    pub registration_date: String,
    #[serde(deserialize_with = "flex::i64")]
    pub stream_id: i64,
    #[serde(deserialize_with = "flex::string")]
    pub stream_name: String,
    #[serde(deserialize_with = "flex::string")]
    pub study_form_short_name: String,
    #[serde(deserialize_with = "flex::i64")]
    pub gender: i64,
    #[serde(deserialize_with = "flex::vec")]
    pub gaming_points: Vec<GamingPoint>,
    #[serde(deserialize_with = "flex::vec")]
    pub spent_gaming_points: Vec<GamingPoint>,
    #[serde(deserialize_with = "flex::i64")]
    pub level: i64,
    pub visibility: Option<Visibility>,
    #[serde(deserialize_with = "flex::opt_string")]
    pub manual_link: Option<String>,
}

/// Учебная группа студента.
#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct Group {
    #[serde(deserialize_with = "flex::i64")]
    pub id: i64,
    #[serde(deserialize_with = "flex::string")]
    pub name: String,
    #[serde(deserialize_with = "flex::bool")]
    pub is_primary: bool,
    #[serde(deserialize_with = "flex::i64")]
    pub group_status: i64,
}

/// Начисленные/потраченные игровые баллы по типу.
#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct GamingPoint {
    /// Имя поля повторяет JSON журнала, поэтому snake_case здесь не приводится.
    #[allow(non_snake_case)]
    #[serde(deserialize_with = "flex::i64")]
    pub new_gaming_point_types__id: i64,
    #[serde(deserialize_with = "flex::i64")]
    pub points: i64,
}

/// Флаги видимости разделов в приложении.
#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct Visibility {
    #[serde(deserialize_with = "flex::bool")]
    pub is_design: bool,
    #[serde(deserialize_with = "flex::bool")]
    pub is_video_courses: bool,
    #[serde(deserialize_with = "flex::bool")]
    pub is_vacancy: bool,
    #[serde(deserialize_with = "flex::bool")]
    pub is_signal: bool,
    #[serde(deserialize_with = "flex::bool")]
    pub is_promo: bool,
}

/// Пара из расписания на день.
#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct ScheduleItem {
    /// Номер пары: журнал отдаёт его и числом, и строкой.
    #[serde(deserialize_with = "flex::opt_i64")]
    pub lesson: Option<i64>,
    #[serde(deserialize_with = "flex::opt_string")]
    pub started_at: Option<String>,
    #[serde(deserialize_with = "flex::opt_string")]
    pub finished_at: Option<String>,
    #[serde(deserialize_with = "flex::opt_string")]
    pub subject_name: Option<String>,
    #[serde(deserialize_with = "flex::opt_string")]
    pub teacher_name: Option<String>,
    #[serde(deserialize_with = "flex::opt_string")]
    pub room_name: Option<String>,
}

/// Одна запись журнала посещаемости.
#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct AttendanceItem {
    #[serde(deserialize_with = "flex::opt_string")]
    pub date_visit: Option<String>,
    #[serde(deserialize_with = "flex::opt_string")]
    pub spec_name: Option<String>,
    #[serde(deserialize_with = "flex::opt_string")]
    pub teacher_name: Option<String>,
    /// 1 — был, 0 — не был.
    #[serde(deserialize_with = "flex::opt_i64")]
    pub status_was: Option<i64>,
    /// Оценка за работу на паре приходит числом (`5`), а не строкой.
    #[serde(deserialize_with = "flex::opt_string")]
    pub class_work_mark: Option<String>,
}

/// Предстоящий экзамен из `dashboard/info/future-exams`.
#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct FutureExam {
    #[serde(deserialize_with = "flex::opt_string")]
    pub spec: Option<String>,
    #[serde(deserialize_with = "flex::opt_string")]
    pub date: Option<String>,
    #[serde(deserialize_with = "flex::opt_i64")]
    pub attestation_type: Option<i64>,
    #[serde(deserialize_with = "flex::opt_i64")]
    pub subject_source: Option<i64>,
    #[serde(deserialize_with = "flex::opt_i64")]
    pub subject_id: Option<i64>,
}

/// Экзамен студента из `progress/operations/student-exams`.
///
/// `mark == 0` вместе с `date == null` — экзамен ещё не сдан, в блок прошедших не попадает.
#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct StudentExam {
    #[serde(deserialize_with = "flex::opt_string")]
    pub teacher: Option<String>,
    #[serde(deserialize_with = "flex::opt_i64")]
    pub mark: Option<i64>,
    #[serde(deserialize_with = "flex::opt_i64")]
    pub mark_type: Option<i64>,
    #[serde(deserialize_with = "flex::opt_string")]
    pub date: Option<String>,
    #[serde(deserialize_with = "flex::opt_string")]
    pub ex_file_name: Option<String>,
    #[serde(deserialize_with = "flex::opt_i64")]
    pub id_file: Option<i64>,
    #[serde(deserialize_with = "flex::opt_i64")]
    pub exam_id: Option<i64>,
    #[serde(deserialize_with = "flex::opt_string")]
    pub file_path: Option<String>,
    #[serde(deserialize_with = "flex::opt_string")]
    pub comment_teach: Option<String>,
    #[serde(deserialize_with = "flex::opt_i64")]
    pub need_access: Option<i64>,
    #[serde(deserialize_with = "flex::opt_i64")]
    pub need_access_stud: Option<i64>,
    #[serde(deserialize_with = "flex::opt_string")]
    pub comment_delete_file: Option<String>,
    #[serde(deserialize_with = "flex::opt_string")]
    pub spec: Option<String>,
    #[serde(deserialize_with = "flex::opt_i64")]
    pub attestation_type: Option<i64>,
    #[serde(deserialize_with = "flex::opt_i64")]
    pub subject_source: Option<i64>,
    #[serde(deserialize_with = "flex::opt_i64")]
    pub subject_id: Option<i64>,
}

/// Отзыв о преподавателе/предмете (`reviews/index/list`).
#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct Review {
    #[serde(deserialize_with = "flex::string")]
    pub date: String,
    #[serde(deserialize_with = "flex::string")]
    pub message: String,
    #[serde(deserialize_with = "flex::string")]
    pub spec: String,
    #[serde(deserialize_with = "flex::string")]
    pub full_spec: String,
    #[serde(deserialize_with = "flex::string")]
    pub teacher: String,
}

/// Профиль студента (`profile/operations/settings`).
#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct Profile {
    #[serde(deserialize_with = "flex::opt_string")]
    pub ful_name: Option<String>,
    #[serde(deserialize_with = "flex::opt_string")]
    pub email: Option<String>,
    #[serde(deserialize_with = "flex::opt_string")]
    pub date_birth: Option<String>,
    #[serde(deserialize_with = "flex::opt_string")]
    pub address: Option<String>,
    #[serde(deserialize_with = "flex::opt_string")]
    pub study: Option<String>,
    #[serde(deserialize_with = "flex::vec")]
    pub phones: Vec<Phone>,
    #[serde(deserialize_with = "flex::vec")]
    pub links: Vec<Link>,
    #[serde(deserialize_with = "flex::opt_i64")]
    pub fill_percentage: Option<i64>,
    #[serde(deserialize_with = "flex::opt_string")]
    pub photo_path: Option<String>,
}

/// Телефон из профиля.
#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct Phone {
    #[serde(deserialize_with = "flex::opt_string")]
    pub phone_number: Option<String>,
}

/// Внешняя ссылка из профиля (VK, Telegram и т.п.).
#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct Link {
    #[serde(deserialize_with = "flex::opt_string")]
    pub name: Option<String>,
    #[serde(deserialize_with = "flex::opt_string")]
    pub value: Option<String>,
}

/// Домашнее задание из списка студента (`homework/operations/list`).
#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct HomeworkItem {
    #[serde(deserialize_with = "flex::i64")]
    pub id: i64,
    #[serde(deserialize_with = "flex::i64")]
    pub id_spec: i64,
    #[serde(deserialize_with = "flex::i64")]
    pub id_teach: i64,
    #[serde(deserialize_with = "flex::i64")]
    pub id_group: i64,
    #[serde(deserialize_with = "flex::string")]
    pub fio_teach: String,
    #[serde(deserialize_with = "flex::string")]
    pub name_spec: String,
    #[serde(deserialize_with = "flex::string")]
    pub theme: String,
    #[serde(deserialize_with = "flex::opt_string")]
    pub comment: Option<String>,
    #[serde(deserialize_with = "flex::string")]
    pub creation_time: String,
    #[serde(deserialize_with = "flex::string")]
    pub completion_time: String,
    #[serde(deserialize_with = "flex::string")]
    pub overdue_time: String,
    #[serde(deserialize_with = "flex::opt_string")]
    pub cover_image: Option<String>,
    #[serde(deserialize_with = "flex::opt_string")]
    pub file_path: Option<String>,
    #[serde(deserialize_with = "flex::opt_string")]
    pub filename: Option<String>,
    #[serde(deserialize_with = "flex::i64")]
    pub status: i64,
    #[serde(deserialize_with = "flex::opt_i64")]
    pub common_status: Option<i64>,
    pub homework_stud: Option<HomeworkStudent>,
    pub homework_comment: Option<HomeworkComment>,
}

/// Ответ студента по конкретному заданию.
#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct HomeworkStudent {
    #[serde(deserialize_with = "flex::i64")]
    pub id: i64,
    #[serde(deserialize_with = "flex::opt_string")]
    pub stud_answer: Option<String>,
    #[serde(deserialize_with = "flex::opt_string")]
    pub filename: Option<String>,
    #[serde(deserialize_with = "flex::opt_string")]
    pub file_path: Option<String>,
    #[serde(deserialize_with = "flex::string")]
    pub creation_time: String,
    /// Оценка: журнал отдаёт её и числом, и строкой.
    #[serde(deserialize_with = "flex::opt_i64")]
    pub mark: Option<i64>,
    #[serde(deserialize_with = "flex::bool")]
    pub auto_mark: bool,
    #[serde(deserialize_with = "flex::opt_string")]
    pub tmp_file: Option<String>,
}

/// Комментарий преподавателя к работе.
#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct HomeworkComment {
    #[serde(deserialize_with = "flex::opt_string")]
    pub text_comment: Option<String>,
    #[serde(deserialize_with = "flex::opt_string")]
    pub attachment: Option<String>,
    #[serde(deserialize_with = "flex::opt_string")]
    pub attachment_path: Option<String>,
    #[serde(deserialize_with = "flex::string")]
    pub date_updated: String,
}

/// Ответ `market/customer/product/list`.
#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct MarketResponse {
    #[serde(deserialize_with = "flex::i64")]
    pub total_count: i64,
    #[serde(deserialize_with = "flex::vec")]
    pub products_list: Vec<MarketItem>,
}

/// Товар внутреннего магазина баллов.
#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct MarketItem {
    #[serde(deserialize_with = "flex::i64")]
    pub id: i64,
    #[serde(deserialize_with = "flex::string")]
    pub title: String,
    #[serde(deserialize_with = "flex::string")]
    pub description: String,
    #[serde(deserialize_with = "flex::opt_string")]
    pub file_name: Option<String>,
    #[serde(deserialize_with = "flex::i64")]
    pub quantity: i64,
    #[serde(deserialize_with = "flex::vec")]
    pub prices: Vec<Price>,
}

/// Конкретная цена товара.
#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(default)]
pub struct Price {
    #[serde(deserialize_with = "flex::i64")]
    pub point_type_id: i64,
    #[serde(deserialize_with = "flex::i64")]
    pub points_sum: i64,
}

/// Результат обхода витрины: собранные товары и код ответа, если сервер отказал.
#[derive(Debug, Clone, Serialize)]
pub struct MarketSnapshot {
    pub items: Vec<MarketItem>,
    pub error_code: Option<u16>,
}

/// Тело `POST market/customer/order/create`.
#[derive(Debug, Serialize)]
pub struct PurchaseRequest {
    pub cart: Cart,
}

/// Корзина заказа.
#[derive(Debug, Serialize)]
pub struct Cart {
    pub notes: Option<String>,
    pub cart_items: Vec<CartItem>,
}

/// Позиция корзины.
#[derive(Debug, Serialize)]
pub struct CartItem {
    pub id: i64,
    pub count: i64,
}

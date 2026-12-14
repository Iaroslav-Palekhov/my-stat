"use strict";

/*
 * Логика mystat: один файл, без сборщиков и зависимостей.
 *
 * Все запросы к журналу идут через Rust-команды (`invoke`), потому что из webview нельзя
 * выставить ни заголовок User-Agent/Referer, ни обойти CORS. Логика экранов повторяет
 * Android-версию: те же эндпоинты, те же состояния (пусто/загрузка/ошибка), тот же кэш
 * уже загруженных данных, чтобы переходы между разделами не дёргали API зря.
 */

const { invoke } = window.__TAURI__.core;

const TELEGRAM_SUPPORT_URL = "https://t.me/alcoholsoft";
const GITHUB_REPO_URL = "https://github.com/Iaroslav-Palekhov/my-stat";

/** Размер страницы журнала: как PAGE_SIZE в HomeworkActivity. */
const PAGE_SIZE = 6;

/** До скольких дней включительно экзамен считается близким. */
const SOON_DAYS = 7;

/** Ограничение на файл решения: он уходит в Rust одним массивом байт. */
const MAX_FILE_BYTES = 8 * 1024 * 1024;

const STATUS_TITLES = {
  1: { text: "Проверено", cls: "status-ok" },
  2: { text: "На проверке", cls: "status-wait" },
  3: { text: "Не сдано", cls: "status-bad" },
  4: { text: "Просрочено", cls: "status-bad" },
};

const PAGES = {
  home: { title: "Главная", load: () => loadSchedule() },
  attendance: { title: "Посещаемость", load: () => loadAttendance() },
  exams: { title: "Экзамены", load: () => loadExams() },
  reviews: { title: "Отзывы", load: () => loadReviews() },
  profile: { title: "Профиль", load: () => loadProfile() },
  homework: { title: "Домашние задания", load: () => loadHomework() },
  market: { title: "Маркет", load: () => loadMarket() },
  settings: { title: "Настройки", load: () => loadSettings() },
};

/** Всё состояние экранов: `null` в кэше означает «ещё не загружали». */
const state = {
  session: null,
  info: null,
  schedule: { date: new Date(), loadedKey: null, items: [] },
  attendance: { items: null },
  exams: { future: null, futureError: null, past: null, pastError: null, loading: false },
  reviews: { items: null },
  profile: { data: null },
  homework: { status: 1, page: 1, lastPage: false, items: [], loaded: false, loading: false },
  market: { items: null },
};

const $ = (selector) => document.querySelector(selector);
const $$ = (selector) => Array.from(document.querySelectorAll(selector));

// ---------- мелкие помощники ----------

/** Экранирование текста из API: данные приходят извне, вставляем только как текст. */
function esc(value) {
  return String(value == null ? "" : value).replace(/[&<>"']/g, (char) => ({
    "&": "&amp;",
    "<": "&lt;",
    ">": "&gt;",
    '"': "&quot;",
    "'": "&#39;",
  }[char]));
}

function normalizeError(error) {
  if (error && typeof error === "object" && typeof error.kind === "string") {
    return error;
  }
  const message = error && error.message ? error.message : String(error);
  return { kind: "unknown", status: null, message };
}

/** Обёртка над invoke: единая обработка ошибок и разлогин при истёкшей сессии. */
async function call(command, args = {}) {
  try {
    return await invoke(command, args);
  } catch (raw) {
    const error = normalizeError(raw);
    if (error.kind === "unauthorized" && state.session && state.session.logged_in) {
      await leaveToLogin("Сессия истекла. Войдите снова.");
    }
    throw error;
  }
}

function toast(message, kind = "") {
  const node = document.createElement("div");
  node.className = `toast ${kind}`;
  node.textContent = message;
  $("#toasts").appendChild(node);
  setTimeout(() => node.remove(), 4200);
}

function openModal(html) {
  const card = $("#modal-card");
  card.innerHTML = html;
  $("#modal").classList.remove("hidden");
  return card;
}

function closeModal() {
  $("#modal").classList.add("hidden");
  $("#modal-card").innerHTML = "";
}

function dateKey(date) {
  const year = date.getFullYear();
  const month = String(date.getMonth() + 1).padStart(2, "0");
  const day = String(date.getDate()).padStart(2, "0");
  return `${year}-${month}-${day}`;
}

function shiftDate(date, days) {
  const copy = new Date(date);
  copy.setDate(copy.getDate() + days);
  return copy;
}

/** «сегодня»/«вчера»/«завтра» вместо даты — как getHumanReadableDate в Android-версии. */
function humanDate(key) {
  const today = dateKey(new Date());
  if (key === today) return "сегодня";
  if (key === dateKey(shiftDate(new Date(), -1))) return "вчера";
  if (key === dateKey(shiftDate(new Date(), 1))) return "завтра";
  return key;
}

/** yyyy-MM-dd → dd.MM.yyyy (даты в журнале приходят ISO-видом). */
function formatDate(value) {
  if (!value) return "";
  const parts = String(value).split("-");
  if (parts.length !== 3) return String(value);
  return `${parts[2]}.${parts[1]}.${parts[0]}`;
}

/** Сколько дней осталось до даты (отрицательное — дата в прошлом). */
function daysUntil(key) {
  const parts = String(key || "").split("-").map(Number);
  if (parts.length !== 3 || parts.some((part) => !Number.isFinite(part))) return null;
  const target = new Date(parts[0], parts[1] - 1, parts[2]);
  const today = new Date();
  today.setHours(0, 0, 0, 0);
  return Math.round((target - today) / 86400000);
}

function markClass(mark) {
  return mark >= 2 && mark <= 5 ? `mark-${mark}` : "mark-2";
}

/** Байты → base64: файл уходит в Rust строкой, а не массивом чисел. */
function toBase64(bytes) {
  const chunk = 0x8000;
  let binary = "";

  for (let offset = 0; offset < bytes.length; offset += chunk) {
    binary += String.fromCharCode.apply(null, bytes.subarray(offset, offset + chunk));
  }

  return btoa(binary);
}

function loadingBlock() {
  return `<div class="loading"><span class="spinner"></span></div>`;
}

function emptyBlock(text) {
  return `<div class="empty">${esc(text)}</div>`;
}

function errorBlock(message, action = "") {
  const button = action
    ? `<button class="btn btn-outline" data-action="${action}">Повторить</button>`
    : "";
  return `<div class="error-block"><span class="muted">${esc(message)}</span>${button}</div>`;
}

// ---------- вход и выход ----------

async function boot() {
  wireStaticHandlers();
  renderLoginHints();

  try {
    state.session = await call("session_status");
  } catch (error) {
    showLoginError(error.message);
    return;
  }

  if (state.session.logged_in) {
    await enterApp();
    return;
  }

  // Данные для автологина есть — пробуем войти молча, как EXTRA_AUTO_LOGIN в Android-версии.
  if (state.session.username) {
    $("#login-username").value = state.session.username;
    $("#login-submit").disabled = true;
    $("#login-submit").textContent = "Входим…";

    try {
      state.session = await call("auto_login");
      await enterApp();
      return;
    } catch (error) {
      showLoginError(error.message);
      renderLoginHints();
    } finally {
      $("#login-submit").disabled = false;
      $("#login-submit").textContent = "Войти";
    }
  }
}

function renderLoginHints() {
  const username = state.session && state.session.username;
  const autoButton = $("#login-auto");

  if (username) {
    autoButton.textContent = `Продолжить как ${username}`;
    autoButton.classList.remove("hidden");
  } else {
    autoButton.classList.add("hidden");
  }
}

function showLoginError(message) {
  const node = $("#login-error");
  if (!message) {
    node.classList.add("hidden");
    node.textContent = "";
    return;
  }
  node.textContent = message;
  node.classList.remove("hidden");
}

async function submitLogin(event) {
  if (event) event.preventDefault();

  const username = $("#login-username").value.trim();
  const password = $("#login-password").value;

  if (!username || !password) {
    showLoginError("Введите логин и пароль.");
    return;
  }

  showLoginError("");
  const button = $("#login-submit");
  button.disabled = true;
  button.textContent = "Входим…";

  try {
    state.session = await call("login", { username, password });
    $("#login-password").value = "";
    await enterApp();
  } catch (error) {
    showLoginError(error.message);
  } finally {
    button.disabled = false;
    button.textContent = "Войти";
  }
}

async function enterApp() {
  $("#screen-login").classList.add("hidden");
  $("#screen-app").classList.remove("hidden");

  const name = (state.session && state.session.full_name) || (state.session && state.session.username) || "Пользователь";
  $("#nav-username").textContent = name;
  $("#home-greeting").textContent = `Привет, ${(state.session && state.session.username) || "Пользователь"}!`;

  loadAppInfo();
  refreshUserInfo();
  await showPage("home");
}

/** Возврат на экран входа: сессия протухла или пользователь вышел сам. */
async function leaveToLogin(message) {
  resetCaches();

  try {
    state.session = await invoke("logout");
  } catch (error) {
    state.session = { logged_in: false, username: state.session ? state.session.username : null, full_name: "" };
  }

  $("#screen-app").classList.add("hidden");
  $("#screen-login").classList.remove("hidden");
  $("#login-username").value = (state.session && state.session.username) || "";
  $("#login-password").value = "";
  renderLoginHints();
  showLoginError(message || "");
}

function resetCaches() {
  state.schedule = { date: new Date(), loadedKey: null, items: [] };
  state.attendance = { items: null };
  state.exams = { future: null, futureError: null, past: null, pastError: null, loading: false };
  state.reviews = { items: null };
  state.profile = { data: null };
  state.homework = { status: 1, page: 1, lastPage: false, items: [], loaded: false, loading: false };
  state.market = { items: null };
  $("#homework-status").value = "1";
}

async function loadAppInfo() {
  try {
    state.info = await call("app_info");
    $("#nav-version").textContent = `v${state.info.version}`;
    $("#settings-version-value").textContent = `Версия ${state.info.version}`;
  } catch (error) {
    // Информация о версии не критична для работы.
  }
}

/** ФИО студента для шапки: команда заодно обновляет группу и id в файле сессии. */
async function refreshUserInfo() {
  try {
    const info = await call("get_user_info");
    if (info.full_name) {
      $("#nav-username").textContent = info.full_name;
      $("#nav-subtitle").textContent = info.group_name || "Top Academy";
    }
  } catch (error) {
    // Не смогли — оставляем логин в шапке.
  }
}

// ---------- навигация ----------

async function showPage(name) {
  const page = PAGES[name];
  if (!page) return;

  $$(".nav-item[data-page]").forEach((item) => {
    item.classList.toggle("active", item.dataset.page === name);
  });

  $$(".page").forEach((section) => section.classList.add("hidden"));
  $(`#page-${name}`).classList.remove("hidden");
  $("#page-title").textContent = page.title;

  await page.load();
}

// ---------- главная: расписание ----------

async function loadSchedule() {
  const key = dateKey(state.schedule.date);
  $("#home-date-label").textContent = `Расписание на ${humanDate(key)}`;

  if (state.schedule.loadedKey === key) {
    renderSchedule(state.schedule.items);
    return;
  }

  const container = $("#home-list");
  container.innerHTML = loadingBlock();

  try {
    const items = await call("get_schedule", { date: key });
    state.schedule.items = items;
    state.schedule.loadedKey = key;
    renderSchedule(items);
  } catch (error) {
    container.innerHTML = errorBlock(error.message, "schedule-retry");
  }
}

function renderSchedule(items) {
  const container = $("#home-list");

  if (!items || items.length === 0) {
    container.innerHTML = emptyBlock("На этот день занятий нет.");
    return;
  }

  container.innerHTML = items
    .map((item) => {
      const lesson = item.lesson ? `${item.lesson}. ` : "";
      const time = item.started_at && item.finished_at ? `${item.started_at} – ${item.finished_at}` : "";
      return `
        <div class="item">
          <div class="item-title">${esc(lesson + (item.subject_name || "Предмет неизвестен"))}</div>
          ${time ? `<div class="item-sub">${esc(time)}</div>` : ""}
          ${item.teacher_name ? `<div class="item-sub">${esc(item.teacher_name)}</div>` : ""}
          ${item.room_name ? `<div class="item-sub">${esc(item.room_name)}</div>` : ""}
        </div>`;
    })
    .join("");
}

// ---------- посещаемость ----------

async function loadAttendance() {
  const container = $("#attendance-list");
  if (state.attendance.items) {
    renderAttendance(state.attendance.items);
    return;
  }

  container.innerHTML = loadingBlock();

  try {
    const items = await call("get_attendance");
    const sorted = items.slice().sort((a, b) => String(b.date_visit || "").localeCompare(String(a.date_visit || "")));
    state.attendance.items = sorted;
    renderAttendance(sorted);
  } catch (error) {
    container.innerHTML = errorBlock(error.message, "attendance-retry");
  }
}

function renderAttendance(items) {
  const container = $("#attendance-list");

  if (!items || items.length === 0) {
    container.innerHTML = emptyBlock("Данные о посещаемости отсутствуют.");
    return;
  }

  container.innerHTML = items
    .map((item) => {
      const wasPresent = item.status_was === 1;
      return `
        <div class="item">
          <div class="item-title">${esc(`${wasPresent ? "Был" : "Не был"} · ${item.date_visit || "—"}`)}</div>
          ${item.spec_name ? `<div class="item-sub">${esc(item.spec_name)}</div>` : ""}
          ${item.teacher_name ? `<div class="item-sub">${esc(item.teacher_name)}</div>` : ""}
          <div class="item-sub" style="color: var(--accent)">Оценка: ${esc(item.class_work_mark || "—")}</div>
        </div>`;
    })
    .join("");
}

// ---------- экзамены ----------

async function loadExams() {
  if (state.exams.loading) return;
  if (state.exams.future && state.exams.past) {
    renderExams();
    return;
  }

  state.exams = { future: null, futureError: null, past: null, pastError: null, loading: true };
  renderExams();

  // Оба запроса уходят параллельно, у каждого блока своя ошибка.
  const future = call("get_future_exams")
    .then((items) => {
      state.exams.future = items.slice().sort((a, b) => String(a.date || "").localeCompare(String(b.date || "")));
    })
    .catch((error) => {
      state.exams.futureError = error.message;
    });

  const past = call("get_past_exams")
    .then((items) => {
      state.exams.past = items
        .filter((item) => item.date)
        .sort((a, b) => String(b.date).localeCompare(String(a.date)));
    })
    .catch((error) => {
      state.exams.pastError = error.message;
    });

  await Promise.all([future, past]);
  state.exams.loading = false;
  renderExams();
}

function renderExams() {
  renderFutureExams();
  renderPastExams();
}

function renderFutureExams() {
  const container = $("#exams-future");

  if (state.exams.future === null) {
    container.innerHTML = state.exams.futureError
      ? errorBlock(state.exams.futureError, "exams-retry")
      : loadingBlock();
    return;
  }

  if (state.exams.future.length === 0) {
    container.innerHTML = emptyBlock("Будущих экзаменов нет");
    return;
  }

  container.innerHTML = state.exams.future
    .map((exam) => {
      const left = daysUntil(exam.date);
      const soon = left !== null && left >= 0 && left <= SOON_DAYS;
      return `
        <div class="item">
          <div class="item-head">
            <span class="item-title">${esc(exam.spec || "Экзамен без названия")}</span>
            ${soon ? `<span class="badge">скоро</span>` : ""}
          </div>
          <div class="item-sub">${esc(exam.date || "Дата не назначена")}</div>
        </div>`;
    })
    .join("");
}

function renderPastExams() {
  const container = $("#exams-past");

  if (state.exams.past === null) {
    container.innerHTML = state.exams.pastError
      ? errorBlock(state.exams.pastError, "exams-retry")
      : loadingBlock();
    return;
  }

  if (state.exams.past.length === 0) {
    container.innerHTML = emptyBlock("Прошедших экзаменов нет");
    return;
  }

  container.innerHTML = state.exams.past
    .map((exam) => {
      const mark = Number(exam.mark);
      const hasMark = Number.isFinite(mark) && mark > 0;
      const comment = exam.comment_teach && exam.comment_teach.trim() !== ""
        ? `<div class="item-note">Комментарий:\n${esc(exam.comment_teach)}</div>`
        : "";
      const file = exam.file_path
        ? `<button class="btn btn-outline" data-action="open-url" data-url="${esc(exam.file_path)}">
             <svg class="icon"><use href="#ic-file"/></svg><span>Открыть файл</span>
           </button>`
        : "";

      return `
        <div class="item">
          <div class="item-head">
            <span class="item-title">${esc(exam.spec || "Экзамен без названия")}</span>
            ${
              hasMark
                ? `<span class="mark-label"><span class="muted">оценка</span><span class="mark ${markClass(mark)}">${mark}</span></span>`
                : ""
            }
          </div>
          <div class="item-sub">${esc(exam.teacher || "Преподаватель не указан")}</div>
          <div class="item-sub">${esc(exam.date || "—")}</div>
          ${file ? `<div class="item-actions">${file}</div>` : ""}
          ${comment}
        </div>`;
    })
    .join("");
}

// ---------- отзывы ----------

async function loadReviews() {
  const container = $("#reviews-list");
  if (state.reviews.items) {
    renderReviews(state.reviews.items);
    return;
  }

  container.innerHTML = loadingBlock();

  try {
    const items = await call("get_reviews");
    state.reviews.items = items;
    renderReviews(items);
  } catch (error) {
    container.innerHTML = errorBlock(error.message);
  }
}

function renderReviews(items) {
  const container = $("#reviews-list");

  if (!items || items.length === 0) {
    container.innerHTML = emptyBlock("Нет отзывов");
    return;
  }

  // Сервер отдаёт новые сверху, а показываем хронологически, как в Android-версии.
  container.innerHTML = items
    .slice()
    .reverse()
    .map((review) => `
      <div class="item">
        <div class="item-sub">${esc(review.date)}</div>
        <div class="item-title">${esc(review.full_spec || review.spec)}</div>
        <div class="item-sub">${esc(review.teacher)}</div>
        <div class="item-note">${esc(review.message)}</div>
      </div>`)
    .join("");
}

// ---------- профиль ----------

async function loadProfile() {
  if (state.profile.data) {
    renderProfile(state.profile.data);
    return;
  }

  $("#profile-card").innerHTML = loadingBlock();

  try {
    const profile = await call("get_profile");
    state.profile.data = profile;
    renderProfile(profile);
  } catch (error) {
    $("#profile-card").innerHTML = errorBlock(error.message, "profile-retry");
  }
}

function renderProfile(profile) {
  const photo = $("#profile-photo");
  photo.onerror = () => photo.classList.add("hidden");

  if (profile.photo_path) {
    photo.src = profile.photo_path;
    photo.classList.remove("hidden");
  } else {
    photo.removeAttribute("src");
    photo.classList.add("hidden");
  }

  $("#profile-name").textContent = profile.ful_name || "Профиль";
  $("#profile-email").textContent = profile.email || "";

  const phones = (profile.phones || []).map((phone) => phone.phone_number || "Не указан").join("\n") || "—";
  const links = (profile.links || [])
    .filter((link) => link.value)
    .map((link) => `${link.name || "Соцсеть"}: ${link.value}`)
    .join("\n") || "—";
  const fill = Number(profile.fill_percentage) || 0;

  const rows = [
    ["ФИО", profile.ful_name],
    ["Email", profile.email],
    ["Дата рождения", profile.date_birth],
    ["Адрес", profile.address],
    ["Учебное заведение", profile.study],
    ["Телефоны", phones],
    ["Соцсети", links],
  ];

  $("#profile-card").innerHTML =
    rows
      .map(([label, value]) => `
        <div class="profile-row">
          <span class="muted small">${esc(label)}</span>
          <span>${esc(value || "Не указано").replace(/\n/g, "<br />")}</span>
        </div>`)
      .join("") +
    `<div class="profile-row">
       <span class="muted small">Заполненность</span>
       <span style="color: var(--accent); font-weight: 600">${fill}%</span>
       <div class="progress"><span style="width: ${Math.min(Math.max(fill, 0), 100)}%"></span></div>
     </div>`;
}

// ---------- домашние задания ----------

async function loadHomework(mode = "auto") {
  if (state.homework.loading) return;

  // Переход на экран: уже загруженный список показываем из кэша, без запроса.
  if (mode === "auto") {
    if (state.homework.loaded) {
      renderHomework();
      return;
    }
    mode = "first";
  }

  const container = $("#homework-list");
  const isFirstPage = mode === "first";
  const page = isFirstPage ? 1 : state.homework.page + 1;

  state.homework.loading = true;
  if (isFirstPage) {
    state.homework.items = [];
    state.homework.lastPage = false;
    container.innerHTML = loadingBlock();
  }

  try {
    const items = await call("get_homework", { page, status: state.homework.status });

    if (isFirstPage) {
      state.homework.items = items;
    } else {
      state.homework.items.push(...items);
    }

    state.homework.page = page;
    state.homework.lastPage = items.length < PAGE_SIZE;
    state.homework.loaded = true;
    state.homework.loading = false;
    renderHomework();
  } catch (error) {
    state.homework.loading = false;
    if (isFirstPage) {
      container.innerHTML = errorBlock(error.message, "homework-retry");
    } else {
      // Список уже показан — хватает уведомления, страницу не сбрасываем.
      toast(error.message, "toast-error");
    }
  }
}

function renderHomework() {
  const container = $("#homework-list");
  const items = state.homework.items;

  if (items.length === 0) {
    container.innerHTML = emptyBlock("Нет домашних заданий");
    return;
  }

  const cards = items.map((homework) => {
    const status = STATUS_TITLES[homework.status] || { text: "Неизвестно", cls: "status-wait" };
    const dates = [
      homework.creation_time ? `Задано: ${formatDate(homework.creation_time)}` : "",
      homework.completion_time ? `Сдать до: ${formatDate(homework.completion_time)}` : "",
    ]
      .filter(Boolean)
      .join(" · ");

    const mark = homework.homework_stud && homework.homework_stud.mark
      ? `<span class="mark ${markClass(Number(homework.homework_stud.mark))}">${esc(homework.homework_stud.mark)}</span>`
      : "";

    const buttons = [];
    if (homework.file_path) {
      buttons.push(
        `<button class="btn btn-outline" data-action="open-url" data-url="${esc(homework.file_path)}">
           <svg class="icon"><use href="#ic-file"/></svg><span>Открыть задание</span>
         </button>`
      );
    }
    if (homework.homework_stud && homework.homework_stud.file_path) {
      buttons.push(
        `<button class="btn btn-outline" data-action="open-url" data-url="${esc(homework.homework_stud.file_path)}">
           <svg class="icon"><use href="#ic-file"/></svg><span>Открыть решение</span>
         </button>`
      );
    }
    if ([2, 3, 4].includes(homework.status)) {
      const label = homework.homework_stud
        ? "Изменить решение"
        : homework.status === 4
          ? "Сдать (просрочено)"
          : homework.status === 3
            ? "Сдать (не сдано)"
            : "Отправить решение";
      buttons.push(
        `<button class="btn ${homework.status === 2 ? "btn-primary" : "btn-danger"}" data-action="homework-submit" data-id="${homework.id}">
           <svg class="icon"><use href="#ic-send"/></svg><span>${esc(label)}</span>
         </button>`
      );
    }
    buttons.push(
      `<button class="btn btn-outline" data-action="homework-details" data-id="${homework.id}">Подробнее</button>`
    );

    return `
      <div class="item">
        <div class="item-head">
          <span class="item-title">${esc(homework.name_spec)}</span>
          ${mark}
        </div>
        <div class="item-sub">${esc(homework.theme)}</div>
        <div class="item-sub">${esc(homework.fio_teach)}</div>
        <div class="item-sub">${esc(dates)}</div>
        <div class="${status.cls} status">${esc(status.text)}</div>
        <div class="item-actions">${buttons.join("")}</div>
      </div>`;
  });

  const more = state.homework.lastPage
    ? ""
    : `<button class="btn btn-outline full" data-action="homework-more">Показать ещё</button>`;

  container.innerHTML = cards.join("") + more;
}

function findHomework(id) {
  return state.homework.items.find((item) => String(item.id) === String(id));
}

function showHomeworkDetails(homework) {
  if (!homework) return;

  const status = STATUS_TITLES[homework.status] || { text: "Неизвестно" };
  const student = homework.homework_stud;
  const lines = [
    homework.name_spec,
    `Тема: ${homework.theme}`,
    homework.fio_teach,
    `Задано: ${formatDate(homework.creation_time)}`,
    `Сдать до: ${formatDate(homework.completion_time)}`,
    `Статус: ${status.text}`,
  ];

  if (homework.comment) {
    lines.push("", `Комментарий:`, homework.comment);
  }

  if (student) {
    lines.push("");
    if (student.stud_answer) lines.push("Ваш ответ:", student.stud_answer);
    if (student.file_path) lines.push(`Файл: ${student.filename || "Файл"}`);
    if (student.mark) lines.push(`Оценка: ${student.mark}`);
  } else {
    lines.push("", "Решение не отправлено");
  }

  openModal(`
    <h3>Информация</h3>
    <div class="modal-text">${esc(lines.join("\n"))}</div>
    <div class="modal-actions"><button class="btn btn-primary" data-action="modal-close">OK</button></div>
  `);
}

function showHomeworkSubmit(homework) {
  if (!homework) return;

  const student = homework.homework_stud;
  const hasSolution = Boolean(student);
  const currentFile = student && student.file_path ? student.filename || "Файл" : "";

  openModal(`
    <h3>${hasSolution ? "Изменить решение" : "Отправить решение"}</h3>
    <form class="modal-form" id="submit-form">
      <label class="field">
        <span>Ответ</span>
        <textarea id="submit-answer" placeholder="Текстовый ответ">${esc((student && student.stud_answer) || "")}</textarea>
      </label>
      <div class="row">
        <label class="field compact">
          <span>Часы</span>
          <input id="submit-hours" type="number" min="0" value="0" />
        </label>
        <label class="field compact">
          <span>Минуты</span>
          <input id="submit-minutes" type="number" min="0" value="0" />
        </label>
      </div>
      <label class="field">
        <span>Файл решения</span>
        <input id="submit-file" type="file" />
        <span class="file-name" id="submit-file-name">${esc(currentFile ? `Текущий: ${currentFile}` : "Файл не выбран")}</span>
      </label>
      <div class="modal-actions">
        <button class="btn btn-outline" type="button" data-action="modal-close">Отмена</button>
        <button class="btn btn-primary" type="submit">${hasSolution ? "Обновить" : "Отправить"}</button>
      </div>
    </form>
  `);

  $("#submit-file").addEventListener("change", (event) => {
    const file = event.target.files[0];
    $("#submit-file-name").textContent = file
      ? `Выбран: ${file.name} (${Math.max(1, Math.round(file.size / 1024))} КБ)`
      : currentFile
        ? `Текущий: ${currentFile}`
        : "Файл не выбран";
  });

  $("#submit-form").addEventListener("submit", (event) => {
    event.preventDefault();
    submitHomework(homework, hasSolution);
  });
}

async function submitHomework(homework, hasSolution) {
  const answer = $("#submit-answer").value;
  const hours = Number($("#submit-hours").value) || 0;
  const minutes = Number($("#submit-minutes").value) || 0;
  const file = $("#submit-file").files[0];
  const hasCurrentFile = Boolean(homework.homework_stud && homework.homework_stud.file_path);

  if (!file && answer.trim() === "" && !hasCurrentFile) {
    toast(hasSolution ? "Добавьте файл или ответ" : "Добавьте файл или текстовый ответ");
    return;
  }

  let fileName = file ? file.name : null;
  let fileBase64 = null;

  if (file) {
    if (file.size > MAX_FILE_BYTES) {
      toast(`Файл больше ${Math.round(MAX_FILE_BYTES / 1024 / 1024)} МБ — уменьшите его размер`, "toast-error");
      return;
    }
    const buffer = await file.arrayBuffer();
    fileBase64 = toBase64(new Uint8Array(buffer));
  }

  const submitButton = $("#submit-form button[type='submit']");
  submitButton.disabled = true;
  submitButton.textContent = "Отправляем…";

  try {
    await call("submit_homework", {
      id: homework.id,
      answer,
      hours,
      minutes,
      fileName,
      fileBase64,
    });

    closeModal();
    toast(hasSolution ? "Решение обновлено" : "Решение отправлено", "toast-ok");
    await loadHomework("first");
  } catch (error) {
    submitButton.disabled = false;
    submitButton.textContent = hasSolution ? "Обновить" : "Отправить";
    toast(error.message, "toast-error");
  }
}

// ---------- маркет ----------

async function loadMarket() {
  const container = $("#market-list");

  if (state.market.items) {
    renderMarket(state.market.items);
    return;
  }

  container.innerHTML = loadingBlock();

  try {
    const snapshot = await call("get_market_products");
    state.market.items = snapshot.items;
    renderMarket(snapshot.items);

    if (snapshot.error_code) {
      toast(`Ошибка сервера: ${snapshot.error_code}`, "toast-error");
    } else if (snapshot.items.length === 0) {
      toast("Товары в маркете отсутствуют");
    }
  } catch (error) {
    container.innerHTML = errorBlock(error.message, "market-retry");
  }
}

function renderMarket(items) {
  const container = $("#market-list");

  if (!items || items.length === 0) {
    container.innerHTML = emptyBlock("Товары в маркете отсутствуют");
    return;
  }

  container.innerHTML = items
    .map((item) => {
      const price = item.prices && item.prices.length > 0 ? `${item.prices[0].points_sum} Топкоинов` : "Цена не указана";
      const image = item.file_name
        ? `<img src="${esc(item.file_name)}" alt="${esc(item.title)}" onerror="this.style.visibility='hidden'" />`
        : "";
      return `
        <div class="product">
          ${image}
          <div class="product-body">
            <span class="product-title">${esc(item.title)}</span>
            <span class="product-description">${esc(item.description)}</span>
            <div class="product-foot">
              <span class="price">${esc(price)}</span>
              <span class="muted small">В наличии: ${esc(item.quantity)}</span>
            </div>
            <button class="btn btn-primary full" data-action="market-buy" data-id="${item.id}">Купить</button>
          </div>
        </div>`;
    })
    .join("");
}

function confirmPurchase(id) {
  const item = (state.market.items || []).find((product) => String(product.id) === String(id));
  if (!item) return;

  const price = item.prices && item.prices.length > 0 ? `${item.prices[0].points_sum} Топкоинов` : "неизвестно";

  openModal(`
    <h3>Подтверждение покупки</h3>
    <div class="modal-text">Вы уверены, что хотите купить:\n\n"${esc(item.title)}" за ${esc(price)}?</div>
    <div class="modal-actions">
      <button class="btn btn-outline" data-action="modal-close">Отмена</button>
      <button class="btn btn-primary" data-action="market-confirm" data-id="${item.id}">Подтвердить</button>
    </div>
  `);
}

async function purchase(id) {
  closeModal();

  try {
    await call("purchase_product", { id: Number(id) });
    const item = (state.market.items || []).find((product) => String(product.id) === String(id));
    toast(`Товар "${item ? item.title : ""}" успешно куплен`, "toast-ok");
    // Наличие и цены могли измениться — витрину перезапрашиваем целиком.
    state.market.items = null;
    await loadMarket();
  } catch (error) {
    toast(error.message, "toast-error");
  }
}

// ---------- настройки ----------

async function loadSettings() {
  if (!state.info) {
    await loadAppInfo();
  }
}

/** Нажатие на строку версии: копируем техинформацию в буфер обмена. */
async function copyAppInfo() {
  const info = state.info || {};
  const text = [
    `Приложение: ${info.app_name || "mystat"}`,
    `Версия: ${info.version || "неизвестно"}`,
    `Идентификатор: ${info.identifier || "ru.senpaisoft.mystat"}`,
    `Система: ${platformName(info.os)} (${info.arch || "?"})`,
  ].join("\n");

  const copied = await copyText(text);
  toast(copied ? "Информация скопирована в буфер обмена" : "Не удалось скопировать", copied ? "toast-ok" : "toast-error");
}

function platformName(os) {
  if (os === "windows") return "Windows";
  if (os === "macos") return "macOS";
  if (os === "linux") return "Linux";
  return os || "неизвестно";
}

/** Буфер обмена: сначала современный API, затем запасной путь через execCommand. */
async function copyText(text) {
  try {
    if (navigator.clipboard && window.isSecureContext) {
      await navigator.clipboard.writeText(text);
      return true;
    }
  } catch (error) {
    // Пробуем запасной вариант ниже.
  }

  try {
    const area = document.createElement("textarea");
    area.value = text;
    area.style.position = "fixed";
    area.style.opacity = "0";
    document.body.appendChild(area);
    area.select();
    const ok = document.execCommand("copy");
    area.remove();
    return ok;
  } catch (error) {
    return false;
  }
}

async function openUrl(url) {
  try {
    await call("open_url", { url });
  } catch (error) {
    toast(error.message, "toast-error");
  }
}

// ---------- обработчики ----------

const actions = {
  "schedule-retry": () => {
    state.schedule.loadedKey = null;
    loadSchedule();
  },
  "attendance-retry": () => {
    state.attendance.items = null;
    loadAttendance();
  },
  "profile-retry": () => {
    state.profile.data = null;
    loadProfile();
  },
  "homework-retry": () => loadHomework("first"),
  "homework-more": () => loadHomework("more"),
  "homework-details": (element) => showHomeworkDetails(findHomework(element.dataset.id)),
  "homework-submit": (element) => showHomeworkSubmit(findHomework(element.dataset.id)),
  "exams-retry": () => {
    state.exams = { future: null, futureError: null, past: null, pastError: null, loading: false };
    loadExams();
  },
  "market-retry": () => {
    state.market.items = null;
    loadMarket();
  },
  "market-buy": (element) => confirmPurchase(element.dataset.id),
  "market-confirm": (element) => purchase(element.dataset.id),
  "open-url": (element) => openUrl(element.dataset.url),
  "settings-copy": () => copyAppInfo(),
  "settings-telegram": () => openUrl(TELEGRAM_SUPPORT_URL),
  "settings-github": () => openUrl(GITHUB_REPO_URL),
  "modal-close": () => closeModal(),
};

function wireStaticHandlers() {
  $("#login-form").addEventListener("submit", submitLogin);
  $("#login-auto").addEventListener("click", async () => {
    try {
      state.session = await call("auto_login");
      await enterApp();
    } catch (error) {
      showLoginError(error.message);
    }
  });

  $("#nav").addEventListener("click", (event) => {
    const item = event.target.closest(".nav-item[data-page]");
    if (item) showPage(item.dataset.page);
  });

  $(".nav-bottom").addEventListener("click", (event) => {
    const item = event.target.closest(".nav-item[data-page]");
    if (item) showPage(item.dataset.page);
  });

  $("#logout").addEventListener("click", () => leaveToLogin("Вы вышли из аккаунта"));
  $("#profile-logout").addEventListener("click", () => leaveToLogin("Вы вышли из аккаунта"));

  $("#home-today").addEventListener("click", () => {
    state.schedule.date = new Date();
    loadSchedule();
  });

  $$("[data-shift]").forEach((button) => {
    button.addEventListener("click", () => {
      state.schedule.date = shiftDate(state.schedule.date, Number(button.dataset.shift));
      loadSchedule();
    });
  });

  $("#homework-status").addEventListener("change", (event) => {
    state.homework.status = Number(event.target.value);
    state.homework.page = 1;
    state.homework.lastPage = false;
    state.homework.items = [];
    state.homework.loaded = false;
    loadHomework("first");
  });

  $("#homework-refresh").addEventListener("click", () => loadHomework("first"));

  $("#market-refresh").addEventListener("click", () => {
    state.market.items = null;
    loadMarket();
  });

  $("#settings-version").addEventListener("click", copyAppInfo);
  $("#settings-telegram").addEventListener("click", () => openUrl(TELEGRAM_SUPPORT_URL));
  $("#settings-github").addEventListener("click", () => openUrl(GITHUB_REPO_URL));

  $("#modal").addEventListener("click", (event) => {
    if (event.target.id === "modal") closeModal();
  });

  document.addEventListener("keydown", (event) => {
    if (event.key === "Escape") closeModal();
  });

  document.addEventListener("click", (event) => {
    const element = event.target.closest("[data-action]");
    if (!element) return;
    const action = actions[element.dataset.action];
    if (!action) return;
    if (element.tagName === "BUTTON") event.preventDefault();
    action(element);
  });
}

boot();

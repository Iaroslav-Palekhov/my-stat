// На Windows в релизе не показываем консольное окно рядом с приложением.
#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

fn main() {
    mystat_lib::run()
}

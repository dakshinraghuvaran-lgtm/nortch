// Release builds are a GUI app: no console window behind the island and dock.
#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

fn main() {
    nortch_lib::run()
}

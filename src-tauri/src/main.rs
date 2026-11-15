// Release builds are a GUI app: no console window behind the island and dock.
#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

fn main() {
    // Helper mode: Nortch runs a copy of itself to draw risky icons (Store apps go
    // through the shell's app folder, which loads third-party code). If that
    // crashes, only the helper dies, never the island and dock.
    let args: Vec<String> = std::env::args().collect();
    if args.get(1).map(String::as_str) == Some("--extract-icon") {
        std::process::exit(nortch_lib::extract_icon_cli(&args[2..]));
    }
    nortch_lib::run()
}

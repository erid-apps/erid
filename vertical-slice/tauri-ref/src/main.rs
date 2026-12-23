//! Referencia Tauri 2 del vertical slice: mismo frontend, mismos comandos y misma autoprueba
//! que la versión Java (Bridge.java y SelfTest.java).

use std::sync::atomic::{AtomicBool, Ordering};
use std::time::Duration;
use tauri::{AppHandle, WebviewWindow};

const SELF_TEST: &str = include_str!("../../src/main/resources/selftest.js");
static TESTING: AtomicBool = AtomicBool::new(false);

#[tauri::command]
async fn erid(window: WebviewWindow, command: String, args: Vec<String>) -> Result<String, String> {
    match command.as_str() {
        "ready" => {
            println!("READY");
            if std::env::var_os("ERID_SELF_TEST").is_some() && !TESTING.swap(true, Ordering::SeqCst) {
                self_test(window)?;
            }
            Ok(String::new())
        }
        "greet" => Ok(format!("Hola, {}, desde Rust", args[0])),
        "divide" => {
            let number = |i: usize| args[i].parse::<i32>().map_err(|e| e.to_string());
            number(0)?
                .checked_div(number(1)?)
                .map(|n| n.to_string())
                .ok_or_else(|| "no se puede dividir entre cero".to_string())
        }
        "slow" => {
            let millis = args[0].parse().map_err(|_| "duración no válida".to_string())?;
            tauri::async_runtime::spawn_blocking(move || std::thread::sleep(Duration::from_millis(millis)))
                .await
                .map_err(|e| e.to_string())?;
            Ok("terminado".to_string())
        }
        other => Err(format!("comando no registrado: {other}")),
    }
}

fn self_test(window: WebviewWindow) -> Result<(), String> {
    let script = format!(
        "(async () => {{ let text; try {{ text = {SELF_TEST}; }} catch (e) {{ text = 'FALLO ' + e; }}\n\
         await window.__TAURI__.core.invoke('report', {{ text }}); }})()"
    );
    window.eval(script).map_err(|e| e.to_string())
}

#[tauri::command]
fn report(app: AppHandle, text: String) {
    println!("{text}");
    app.exit(i32::from(text.contains("FALLO")));
}

fn main() {
    tauri::Builder::default()
        .invoke_handler(tauri::generate_handler![erid, report])
        .run(tauri::generate_context!())
        .expect("error al arrancar Tauri");
}

# Erid

Framework de código abierto para aplicaciones de escritorio: lógica en **Java 25**, interfaz en **React/TypeScript** sobre el WebView del sistema, y binarios con **GraalVM Native Image**.

> **Estado: experimental (v0.1 en desarrollo). Solo funciona en Linux** (probado en NixOS x86_64 con Wayland, GTK 4 y WebKitGTK 6.0). macOS y Windows son objetivos, pero no están implementados ni probados.

## Qué hay

- Interfaz servida desde `erid://localhost`, sin servidor HTTP ni puertos abiertos.
- Comandos de JavaScript a Java y eventos de Java a JavaScript.
- Navegación externa bloqueada y CSP estricta por defecto.
- Modo desarrollo con Vite y recarga en caliente, solo en la JVM.
- Una sola ventana por proceso.

La API todavía puede cambiar.

> **Si escribes una aplicación sobre Erid:** llama a `System.exit(0)` justo después de `Erid.run(...)`. Es provisional; sin ello el proceso puede abortar o colgarse al salir, según la versión de WebKitGTK ([detalle](docs/design/webview-api.md#salida-del-proceso-provisional)).

| Carpeta | Contenido |
|---|---|
| `framework/` | El framework: `webview-api`, `webview-avaje`, el SDK de JavaScript (`js/`) y la aplicación de ejemplo (`webview-demo`) |
| `docs/` | Decisiones (`adr/`), diseños (`design/`) y auditorías (`audits/`) |
| `vertical-slice/` | Primer prototipo y entorno de Nix que usa el framework |
| `prototypes/` | Pruebas de concepto archivadas |
| `PROJECT_TRUTH.md` | Investigación, evidencia y estado del proyecto |

## Requisitos

- Linux x86_64 con sesión gráfica.
- [Nix](https://nixos.org/download/) con `nix-command` y `flakes` activados.

`vertical-slice/env.sh` entra en un shell con GraalVM, Maven, Node, pnpm, GTK y WebKitGTK, y deja las cachés de Maven, pnpm y la aplicación en `vertical-slice/.cache/`. Todos los comandos se ejecutan **desde la raíz del repositorio**.

## Preparación (una vez, necesita red)

```sh
./vertical-slice/env.sh sh -c 'cd framework/webview-demo/frontend && pnpm install --frozen-lockfile && pnpm build'
./vertical-slice/env.sh sh -c 'cd framework && mvn -B -Pnative package'
```

La primera vez se descargan las herramientas y las dependencias. La compilación nativa consume bastante memoria y tarda más que el resto.

## Arrancar la demo

```sh
./vertical-slice/env.sh framework/webview-demo/target/erid-demo
```

### Modo desarrollo

En una terminal, el servidor de Vite:

```sh
./vertical-slice/env.sh sh -c 'cd framework/webview-demo/frontend && node_modules/.bin/vite'
```

En otra, la demo en la JVM apuntando a ese servidor:

```sh
./vertical-slice/env.sh sh -c '
  m2=vertical-slice/.cache/m2
  cp=$(printf "%s:" framework/webview-*/target/webview-*-0.1.0-SNAPSHOT.jar)
  cp=$cp$m2/io/avaje/webview/avaje-webview/1.0-RC1/avaje-webview-1.0-RC1.jar
  cp=$cp:$m2/org/jspecify/jspecify/1.0.1/jspecify-1.0.1.jar
  ERID_DEV_SERVER=http://localhost:5173 java --enable-native-access=ALL-UNNAMED -cp "$cp" dev.erid.demo.Main
'
```

`ERID_DEV_SERVER` la lee la demo, no Erid: cada aplicación decide cuándo llamar a `devServer(...)`. Si una aplicación relaja su CSP en Java, debe relajar lo mismo en `vite.config.ts`.

## Pruebas

```sh
./vertical-slice/env.sh framework/run-tests.sh
```

Compila y ejecuta la autoprueba en JVM, en Native Image y en modo desarrollo. Abre y cierra ventanas varias veces, usa el puerto 5179 y termina con código 0 si todo pasa. Funciona **sin red**, así que requiere haber hecho antes la preparación.

Las pruebas sin ventana (no necesitan pantalla ni WebKit) se pueden correr solas:

```sh
./vertical-slice/env.sh framework/run-tests.sh --unit
```

Con Maven, `mvn test` (o `mvn -o test` sin red) ejecuta esas mismas pruebas unitarias y nada más; las de ventana solo están en `run-tests.sh`:

```sh
./vertical-slice/env.sh sh -c 'cd framework && mvn -o test'
```

## Licencia

[Apache License 2.0](LICENSE).

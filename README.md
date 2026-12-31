<p align="center">
  <img src="docs/assets/erid.svg" alt="Erid" width="160" />
</p>

# Erid

Framework de código abierto para aplicaciones de escritorio: lógica en **Java 25**, interfaz en **React/TypeScript** sobre el WebView del sistema, y binarios con **GraalVM Native Image**.

> **Estado: `v0.1.0-alpha.3`, pre-release alpha.** La API todavía puede cambiar. **Solo funciona en Linux** (GTK 4 y WebKitGTK 6.0); macOS y Windows son objetivos, pero no están implementados ni probados.

Probado con Java 25, GraalVM Native Image, React 19 y Vite, en x86_64:

- en CI, sobre Ubuntu 24.04 (WebKitGTK 2.52.6) con Xvfb;
- en local, sobre NixOS (WebKitGTK 2.54.3) con Wayland.

## Qué hay

- Interfaz servida desde `erid://localhost`, sin servidor HTTP ni puertos abiertos.
- Comandos de JavaScript a Java y eventos de Java a JavaScript.
- Navegación externa bloqueada y CSP estricta por defecto.
- Modo desarrollo con Vite y recarga en caliente, solo en la JVM.
- Una sola ventana por proceso.

> **Si escribes una aplicación sobre Erid, llama a `System.exit(0)` justo después de `Erid.run(...)`.** Es obligatorio y provisional ([por qué](#cierre-y-salida-del-proceso)).

| Carpeta | Contenido |
|---|---|
| `framework/` | El framework: `webview-api`, `webview-avaje`, el SDK de JavaScript (`js/`) y la aplicación de ejemplo (`webview-demo`) |
| `docs/` | Decisiones (`adr/`), diseños (`design/`) y auditorías (`audits/`) |
| `vertical-slice/` | Primer prototipo y entorno de Nix que usa el framework |
| `prototypes/` | Pruebas de concepto archivadas |
| `PROJECT_TRUTH.md` | Investigación, evidencia y estado del proyecto |

## Límites conocidos de `v0.1.0-alpha.3`

El contrato completo está en [el diseño de la API](docs/design/webview-api.md).

### Cierre y salida del proceso

- **`System.exit(0)` tras `Erid.run(...)` es obligatorio.** Sin él, en la JVM el proceso falla al salir de forma muy frecuente, aunque no siempre: aborta con `SIGABRT` (código 134) y a veces se queda colgado. Ocurre tanto si cierra el programa como si cierra el usuario. La CI comprueba con WebKitGTK 2.52.6 que sin la llamada aborta ([`exit-control.sh`](framework/exit-control.sh)); con 2.54.3 se ha comprobado a mano. En Native Image con 2.54.3 no se reprodujo ([detalle](docs/design/webview-api.md#salida-del-proceso-provisional)).
- En X11, si otro programa destruye la ventana sin pedir que se cierre (`XDestroyWindow`, p. ej. `xdotool windowclose`), el proceso sigue vivo hasta que recibe `SIGTERM`. Visto en Kali.
- Al cerrar se espera hasta 5 s a los comandos en curso, sin interrumpirlos. Si alguno sigue en marcha, se avisa en `stderr`. Con `SIGTERM` pasa lo mismo y el proceso sale con 143. A las cargas de `AssetLoader` no se las espera ([detalle](docs/design/webview-api.md#comandos-en-curso-al-cerrar)).

### Caída del proceso web

- La primera vez que cae `WebKitWebProcess` se recarga la página (o se navega a la inicial, si aún no había cargado).
- Si vuelve a caer antes de 30 s, se cierra la ventana y **`Erid.run` retorna con normalidad, sin invocar `onCloseRequested`**: la aplicación no puede distinguirlo de un cierre por `close()`. Avisar de ello queda para la v0.2.
- El estado en memoria de la página que no se haya guardado se pierde ([detalle](docs/design/webview-api.md#caída-del-proceso-web)).

### Carga de assets

- `AssetLoader` se ejecuta en hilos virtuales y **en paralelo**: tiene que ser seguro entre hilos. Cada cuerpo se lee entero en memoria.
- Hay un tope interno, sin API para cambiarlo, de **8 cargas a la vez por página**. Al navegar, recargar o caer el proceso web, la página nueva tiene sus 8 huecos.
- Una petición recibe **503** si pasan 30 s sin que se libere ningún hueco; mientras la cola avance, espera.
- El tope acota el heap de Java, **no la memoria total**: WebKit guarda una copia nativa de cada respuesta hasta leerla. Con 60 assets de 8 MB y `-Xmx256m` se entregan los 60, con un pico de 1,4–1,6 GB en el proceso.
- Las cargas de una página anterior no frenan a la nueva, pero si un `AssetLoader` no retorna, conserva su hilo y su memoria hasta que termine o salga el proceso.
- **El tope es por página, no global.** Tras recargar o navegar, las cargas de la página anterior siguen en curso mientras la nueva usa sus 8 huecos. En la auditoría se alcanzaron 128 simultáneas con 15 recargas seguidas y cargas de 5 s.
- **Cancelar una petición no libera su hueco.** WebKitGTK 6.0 no avisa de la cancelación (revisadas las cabeceras de 2.54.3): la carga lo ocupa hasta que termina o se cambia de página ([detalle](docs/design/webview-api.md#assetloader)).

### Seguridad y permisos

- **La página no puede leer el portapapeles** (`navigator.clipboard.readText()` y `read()`, `document.execCommand("paste")`), y eso no se puede permitir. Ctrl+C y Ctrl+V funcionan.
- **En `main`, aún sin publicar (`alpha.4`):** una aplicación puede conceder `Capability.CLIPBOARD_READ` y leer el texto con `readClipboardText()`, desde Java y GDK. Concedida, cualquier script de la aplicación puede leerlo **sin gesto del usuario**. En X11, más de 256 KiB copiados desde otra aplicación GTK4 no llegan ([detalle](docs/adr/0003-scoped-permissions.md#8-portapapeles-24)). Sin probar en Wayland.
- **Escribir en el portapapeles sin gesto del usuario está bloqueado, pero con gesto no**, como en un navegador. Un manejador de un evento enviado desde Java con `emit` cuenta como gesto: ahí la página puede escribir sin que el usuario haya hecho nada.
- Registrar un comando es concederlo: la página puede invocar cualquier comando registrado. Los nombres deben cumplir `[A-Za-z][A-Za-z0-9_.-]{0,63}` ([ADR 0003](docs/adr/0003-scoped-permissions.md)). Toda solicitud de permiso de WebKit (ubicación, notificaciones, bloqueo del puntero) se deniega, sin forma de habilitarla, y el puente solo atiende al origen propio. El [ADR 0002](docs/adr/0002-avaje-webview-adoption-and-upstream-strategy.md) sigue «Propuesto», con revisión el 20-01-2027.

### Sin medir o sin validar

- **Rendimiento:** las cifras de [`results.json`](framework/results.json) son del 23-12-2026, anteriores a la CSP, a la carga asíncrona de assets y a su tope. Se volverán a medir, junto con el umbral de memoria (PSS).
- **Validado para `v0.1.0-alpha.3`** sobre `4f5f4f5` (mismo código; después solo cambian la versión y la documentación), en Fedora 44 (Wayland, SELinux `Enforcing`, sin Nix) y Kali Linux (X11, con Nix):
  - Con las pruebas automáticas (`run-tests.sh --jvm`): sin fallos en ambos.
  - A mano, con `ERID_SCENARIO=clipboard`: la página no pudo leer el portapapeles, ni al cargar ni con un clic, y se deniegan la ubicación y el bloqueo del puntero; la demo se cierra con código 0. Las notificaciones se vieron denegadas en Kali; en Fedora no se anotó el resultado por separado. Ctrl+C y Ctrl+V funcionan en Fedora; en Kali no se confirmaron en esta pasada.
- **Validado a mano fuera de NixOS** (sobre `v0.1.0-alpha.1`), en ambos casos con render por software (`llvmpipe`):
  - Fedora 45 (Wayland, SELinux `Enforcing`, WebKitGTK 2.54.5, OpenJDK 25, sin Nix): `run-tests.sh --jvm` sin fallos y sin denegaciones de SELinux, `exit-control.sh` aborta como se espera y la demo se cierra con su botón y código 0.
  - Kali Rolling (X11): `env.sh` funciona sin definir `NIX_CONFIG`, y la demo en la JVM se cierra desde el gestor de ventanas con código 0.
- **Sin validar:** el menú contextual «Pegar», la cámara y el micrófono, la redirección de `devServer` hacia fuera, Native Image en Fedora y en Kali, `env.sh` en Fedora (bloqueado por [NixOS/nix#2374](https://github.com/NixOS/nix/issues/2374)) y una GPU real. Ninguna prueba comprueba el aislamiento del sandbox de WebKit; la CI lo deja activo y usa Xvfb, sin GPU.
- No hay artefactos ni binarios publicados: se compila desde el código.
- **El binario nativo compilado en el `devShell` de Nix no es portable:** su intérprete y su `RUNPATH` apuntan a `/nix/store`, y GTK y WebKitGTK solo se encuentran dentro del shell. El empaquetado está pendiente.

## Requisitos

- Linux x86_64 con sesión gráfica.
- [Nix](https://nixos.org/download/). No hace falta activar `nix-command` ni `flakes`: `vertical-slice/env.sh` los pide al llamar a Nix.
- Git.

> **Con SELinux en `Enforcing`** (p. ej., Fedora), el instalador oficial de Nix falla ([NixOS/nix#2374](https://github.com/NixOS/nix/issues/2374)). En ese caso se puede [compilar y probar en la JVM sin Nix](#sin-nix-solo-jvm).

`vertical-slice/env.sh` entra en un shell con GraalVM, Maven, Node, pnpm, GTK y WebKitGTK, y deja las cachés de Maven, pnpm y la aplicación en `vertical-slice/.cache/`. Todos los comandos se ejecutan **desde la raíz del repositorio**.

## Preparación (una vez, necesita red)

```sh
git clone https://github.com/erid-apps/erid.git
cd erid
./vertical-slice/env.sh sh -c 'cd framework/webview-demo/frontend && pnpm install --frozen-lockfile && pnpm build'
./vertical-slice/env.sh sh -c 'cd framework && mvn -B -Pnative package'
```

La primera vez se descargan las herramientas y las dependencias. La compilación nativa consume bastante memoria y tarda más que el resto.

## Arrancar la demo

```sh
./vertical-slice/env.sh framework/webview-demo/target/erid-demo
```

La ventana muestra solo `Erid` y `evento desde onReady`, y espera a que la cierres.

### Sin Nix (solo JVM)

Hacen falta JDK 25, Maven, Node 22, `pnpm` 11 y los paquetes `gtk4` y `webkitgtk6.0` del sistema (nombres de Fedora). Desde la raíz del repositorio, esto descarga las dependencias, compila, prueba en la JVM (abre muchas ventanas; ver [Pruebas](#pruebas)) y arranca la demo:

```sh
ERID_ONLINE=1 framework/run-tests.sh --jvm
m2=vertical-slice/.cache/m2
cp=$(printf "%s:" framework/webview-*/target/webview-*-0.1.0-alpha.3.jar)
cp=$cp$m2/io/avaje/webview/avaje-webview/1.0-RC2/avaje-webview-1.0-RC2.jar
cp=$cp:$m2/org/jspecify/jspecify/1.0.1/jspecify-1.0.1.jar
java --enable-native-access=ALL-UNNAMED -cp "$cp" dev.erid.demo.Main
```

Native Image sin Nix no se ha probado.

### Modo desarrollo

En una terminal, el servidor de Vite:

```sh
./vertical-slice/env.sh sh -c 'cd framework/webview-demo/frontend && node_modules/.bin/vite'
```

En otra, la demo en la JVM apuntando a ese servidor:

```sh
./vertical-slice/env.sh sh -c '
  m2=vertical-slice/.cache/m2
  cp=$(printf "%s:" framework/webview-*/target/webview-*-0.1.0-alpha.3.jar)
  cp=$cp$m2/io/avaje/webview/avaje-webview/1.0-RC2/avaje-webview-1.0-RC2.jar
  cp=$cp:$m2/org/jspecify/jspecify/1.0.1/jspecify-1.0.1.jar
  ERID_DEV_SERVER=http://localhost:5173 java --enable-native-access=ALL-UNNAMED -cp "$cp" dev.erid.demo.Main
'
```

`ERID_DEV_SERVER` la lee la demo, no Erid: cada aplicación decide cuándo llamar a `devServer(...)`. Si una aplicación relaja su CSP en Java, debe relajar lo mismo en `vite.config.ts`.

## Pruebas

```sh
./vertical-slice/env.sh framework/run-tests.sh
```

Compila y ejecuta en JVM y en Native Image (con `--jvm`, solo en la JVM) las pruebas unitarias, la autoprueba y los escenarios que se observan desde fuera:

- salida con `System.exit` desde distintos puntos, `SIGTERM` con un comando en curso y salidas limpias con `System.exit(0)`;
- caída de `WebKitWebProcess`, antes y después de cargar la primera página;
- recarga y caída con los 8 huecos de carga ocupados, y 60 assets grandes a la vez;
- modo desarrollo con Vite (solo en la JVM).

**Sustituyen el contenido del portapapeles** con textos de prueba. No las corras a la vez en máquinas virtuales o sesiones que lo compartan (p. ej. con `spice-vdagent`): se pisan y fallan.

Abre y cierra ventanas muchas veces, mata procesos web de la propia demo, usa el puerto 5179 y termina con código 0 si todo pasa. Funciona **sin red**, así que requiere haber hecho antes la preparación. Si lo lanzas antes (con `vertical-slice/.cache/` vacío), necesita `ERID_ONLINE=1`:

```sh
ERID_ONLINE=1 ./vertical-slice/env.sh framework/run-tests.sh
```

El control negativo de la salida va aparte, porque **hace abortar la demo a propósito** (el sistema puede guardar los volcados). Ejecuta las pruebas de salida sin `System.exit(0)` y falla si no abortan. Usa lo que compiló `run-tests.sh`:

```sh
./vertical-slice/env.sh framework/exit-control.sh
```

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

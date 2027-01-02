# Erid — Project Truth

> **Tipo:** documento vivo de contexto y referencia del proyecto  
> **Fecha de corte:** 23 de diciembre de 2026 (política propuesta de descargas parciales y reanudación)  
> **Estado:** exploración arquitectónica; todavía no es una especificación aprobada ni un compromiso de implementación.  
> **Nombre del proyecto:** Erid ([ADR 0001](docs/adr/0001-close-tuf-poc-and-prioritize-core-mvp.md)).  
> **Nombre de la CLI:** pendiente.  
> **Repositorio:** `erid`.

---

## 0. Cómo utilizar este documento

Este archivo concentra exclusivamente el contexto del proyecto para poder continuar el trabajo en otras sesiones o con otras IA.

### Estados utilizados

- **INTENCIÓN CONFIRMADA:** expresa el objetivo o una restricción declarada por el usuario.
- **PROPUESTA:** recomendación técnica planteada durante el análisis. No debe convertirse automáticamente en requisito definitivo.
- **POR VALIDAR:** necesita un prototipo, benchmark, auditoría o consulta de documentación adicional.
- **PENDIENTE DE DECISIÓN:** requiere una elección explícita del responsable del proyecto.
- **FUERA DEL MVP:** no se contempla para la primera versión, aunque podría evaluarse después.

### Instrucciones para futuras IA y colaboradores

1. Leer este documento antes de recomendar arquitectura, generar código o proponer cambios de alcance.
2. No presentar una propuesta como decisión aprobada.
3. No inventar el nombre del proyecto, del comando CLI, versiones, métricas, compatibilidad o funcionalidades.
4. Existen el repositorio `erid`, el [ADR 0001](docs/adr/0001-close-tuf-poc-and-prioritize-core-mvp.md) y los prototipos archivados de la PoC TUF (`prototypes/tuf-compare/`), que son experimentales y no forman parte del producto. El slice experimental está en `vertical-slice/` (evidencia en 3.8). Hay una primera comparación mínima frente a Tauri 2 (3.8). Existe código inicial del framework en `framework/`, solo para Linux (3.8, «Código inicial del framework»): no dar por hecho nada que no esté allí.
5. Mantener el requisito de bajo consumo como criterio central. Una implementación que simplemente funcione no demuestra que cumpla el propósito.
6. Priorizar entregas verticales pequeñas y verificables. El proyecto corre riesgo de abandono si la primera versión útil se prolonga más de un año.
7. Verificar documentación primaria y versiones actuales antes de modificar decisiones técnicas dependientes de versiones.
8. Si se implementa algo, actualizar este documento o crear un ADR (Architecture Decision Record) que explique qué cambió, por qué y qué evidencia lo respalda.

---

# 1. Identidad y propósito

## 1.1. Intención del proyecto — confirmada

Crear un framework de escritorio multiplataforma, de código abierto, que permita desarrollar aplicaciones con:

- **Backend local en Java:** Java se encarga de la lógica de negocio y las operaciones locales.
- **Frontend web:** React y TypeScript serán la primera experiencia de desarrollo contemplada, sin limitar el framework a React.
- **WebView del sistema operativo:** reutilizar el motor web disponible en el sistema en lugar de distribuir Chromium completo como opción predeterminada.
- **Ejecutable nativo de producción:** evitar exigir una JVM convencional al usuario final.
- **Comunicación directa entre frontend y backend:** no depender de un servidor HTTP local únicamente para que JavaScript invoque Java.
- **CLI y herramientas integradas:** reducir la fricción de instalación, configuración, desarrollo, compilación y empaquetado.

La inspiración principal es Tauri, especialmente su enfoque de WebView del sistema y una huella de recursos contenida. No se pretende copiar todo su alcance ni reemplazarlo funcionalmente desde el primer lanzamiento.

## 1.2. Modelo del proyecto — confirmado

- Será un proyecto **open source**.
- Licencia: **Apache-2.0** (decidida el 23-12-2026; texto en `LICENSE`).
- El objetivo declarado no es venderlo ni convertirlo inicialmente en un producto comercial.
- Debe permanecer accesible para que cualquier persona interesada pueda estudiarlo, utilizarlo y continuar su desarrollo.
- Se contempla utilizar IA para desarrollar al menos los cimientos. El código generado deberá revisarse, probarse y documentarse; la IA no sustituye la validación de la integración nativa.

## 1.3. Restricción de tiempo — confirmada

El proyecto debe producir resultados útiles mucho antes de superar un año de desarrollo. El usuario considera probable abandonar un proyecto que tarde más de un año en ofrecer una base tangible.

Por tanto:

- No intentar reproducir toda la superficie de Tauri en la primera versión.
- Publicar una prueba técnica y una primera versión pequeña tan pronto como sean reproducibles.
- No construir CLI, plugins avanzados o múltiples backends antes de probar la viabilidad del núcleo.

## 1.4. Criterio rector — confirmado

El consumo de recursos es una condición central. Si el resultado consume significativamente más recursos que Tauri, el framework pierde parte importante de su razón de existir; el usuario considera que muchos desarrolladores preferirían entonces Electron por su ecosistema y madurez.

No hay aún un umbral numérico de memoria, CPU, arranque o tamaño aprobado. No prometer equivalencia con Tauri hasta medirla.

---

# 2. Alcance funcional

## 2.1. Lo que sí se busca

- Aplicaciones desktop locales.
- Java como lenguaje de lógica de negocio.
- UI web desacoplada, comenzando con React + Vite + TypeScript.
- Comunicación Java ↔ JavaScript con una API cómoda y tipada.
- Acceso controlado a capacidades del escritorio.
- Desarrollo con hot reload cuando sea posible.
- Compilación nativa para distribución.
- Instalación del framework sencilla y con pocos requisitos globales.
- Libertad de herramientas frontend y Java, sin imponer un único gestor de paquetes o sistema de build.

## 2.2. Lo que no se busca en el núcleo

- Un backend remoto o una arquitectura cliente-servidor tradicional como requisito. El usuario ya maneja APIs y cliente-servidor; el caso de uso actual es lógica de negocio local.
- Un servidor HTTP local obligatorio para el bridge en producción.
- Chromium embebido como opción predeterminada.
- Una JVM convencional obligatoria para ejecutar la aplicación final.
- Una dependencia obligatoria de Spring, Quarkus, Micronaut u otro framework empresarial.
- Un IDE concreto.
- Android Studio, SDK Android o soporte móvil en el MVP.
- .NET como requisito del framework.
- Reimplementar Maven, Gradle, npm, pnpm o los gestores de paquetes del sistema.

---

# 3. Hipótesis técnica principal

## 3.1. Arquitectura propuesta

**Java 25 + GraalVM Native Image + FFM + WebView nativo del sistema.**

Flujo conceptual de producción:

```text
Frontend compilado (React / Vue / Svelte / otros)
                  │
                  ▼
             JavaScript SDK
                  │
           Bridge / IPC local
                  │
                  ▼
       Backend Java compilado AOT
        (GraalVM Native Image)
                  │
                  ▼
            FFM / WebView API
                  │
                  ▼
        WebView del sistema operativo
```

Esta arquitectura es una **hipótesis por validar**, no una garantía de rendimiento.

### Por qué se considera

- Java 25 es una versión LTS.
- La API Foreign Function & Memory (FFM) quedó estandarizada en JDK 22.
- GraalVM 25 habilita el soporte FFM en Native Image de forma predeterminada.
- Native Image genera un ejecutable específico para sistema operativo y arquitectura, con las clases y el runtime necesario incorporados; el usuario final no necesita instalar una JVM separada.
- Reutilizar el WebView del sistema evita incluir un Chromium completo en el paquete estándar.

**Importante:** un ejecutable Native Image no es “Java sin runtime”; incluye el runtime necesario derivado de la aplicación y del JDK. La ventaja buscada es no requerir una JVM externa convencional.

## 3.2. Java 25

**PROPUESTA:** Java 25 como baseline inicial de desarrollo y compilación.

Java 25 es LTS según el roadmap de Oracle. El baseline deberá revisarse antes de establecer la compatibilidad pública, considerando también distribuciones OpenJDK y GraalVM, no solo Oracle JDK.

Java 25 no debería ser un requisito que el usuario final tenga que instalar para ejecutar una aplicación ya empaquetada.

## 3.3. GraalVM Native Image

**PROPUESTA:** utilizar Native Image para las aplicaciones de producción.

Beneficios esperados:

- No exigir una JVM externa.
- Arranque potencialmente rápido.
- Menor huella que una aplicación ejecutada sobre una JVM convencional, dependiendo de la carga y dependencias.
- Distribución como ejecutable nativo.

Riesgos y restricciones:

- análisis estático de alcanzabilidad;
- reflexión, proxies, carga dinámica, serialización y recursos pueden requerir metadatos o generación en build-time;
- bibliotecas con comportamiento dinámico pueden necesitar ajustes;
- compilación específica por sistema operativo y arquitectura;
- disponibilidad de toolchain nativa por plataforma.

No prometer compatibilidad con cualquier dependencia Java. El framework debe documentar y probar la compatibilidad Native Image de sus módulos.

## 3.4. FFM

**PROPUESTA:** usar Foreign Function & Memory para llamadas nativas cuando corresponda, evitando depender de JNI/JNA como mecanismo central.

FFM está estandarizada desde JDK 22. GraalVM 25 documenta su soporte en Native Image. Aun así, la integración real, ciclo de vida de memoria nativa, upcalls/downcalls y permisos de acceso nativo deben probarse con el WebView seleccionado.

## 3.5. WebView y biblioteca candidata

**CANDIDATO PRINCIPAL PARA EL PROTOTIPO:** [Avaje Webview](https://github.com/avaje/avaje-webview).

El README del repositorio declara:

- implementación Java pura basada en Java 25 FFM;
- WebKitGTK 6.0 en Linux;
- WKWebView en macOS;
- WebView2 en Windows;
- bindings Java → JavaScript que devuelven promesas;
- soporte declarado para GraalVM Native Image;
- licencia MIT visible en el repositorio.

Requisitos Linux mencionados por el proyecto: GTK4, WebKitGTK 6.0 y JavaScriptCoreGTK 6.0.

**No está decidido que Avaje sea una dependencia definitiva.** Antes hay que revisar actividad, API, limitaciones, issues, licencia del código y dependencias, compatibilidad Native Image demostrable y capacidad de cargar assets locales con un origen seguro.

La biblioteca es una posible base de bajo nivel, no un sustituto del framework completo.

Primeras observaciones del prototipo, incluida la compatibilidad con Native Image, en 3.8.

**PROPUESTA** ([ADR 0002](docs/adr/0002-avaje-webview-adoption-and-upstream-strategy.md), estado «Propuesto»): adopción provisional de Avaje 1.0-RC1 detrás de una interfaz propia, contribución aguas arriba primero y revisión a las cuatro semanas. macOS y Windows se han deducido del bytecode y la documentación; falta validarlos en hardware real.

## 3.6. Motores por plataforma — arquitectura objetivo

| Plataforma | WebView candidato | Dependencia / asunto |
|---|---|---|
| Windows | Microsoft Edge WebView2 | Comprobar WebView2 Runtime; decidir Evergreen o Fixed Version según el caso. |
| Linux | WebKitGTK 6.0 | GTK4, WebKitGTK y JavaScriptCoreGTK del sistema. |
| macOS | WKWebView | WebKit integrado en el sistema. |

La selección está basada en el soporte que declara Avaje Webview y debe verificarse con pruebas reales.

## 3.7. Sin servidor HTTP local

**OBJETIVO:** el bridge de producción no debe depender de levantar un servidor HTTP local para que React invoque Java.

**POR VALIDAR:** estrategia segura de carga de HTML, CSS, JS, fuentes, imágenes y otros assets locales. No declarar resuelto el origen `app://localhost` ni un protocolo equivalente hasta implementarlo y probarlo en los tres motores.

**Estado (23-12-2026):** probado solo en Linux/WebKitGTK 6.0 con `erid://localhost/` (3.8, «Origen propio»). macOS y Windows siguen sin probar.

Puede existir un servidor de desarrollo de Vite durante `dev`; eso no implica que el bridge de producción use HTTP.

---

## 3.8. Evidencia del vertical slice en Linux: JVM, Native Image y referencia Tauri 2 (23-12-2026)

Código experimental en `vertical-slice/`; no es código del framework. **Esta evidencia no decide la adopción de Avaje** (ver 12.2, punto 3).

**Entorno:** NixOS 26.05 x86_64, kernel 6.18.57, 8 hilos, 15 GiB de RAM, sesión Wayland (Hyprland); GraalVM CE 25.0.2, Maven 3.9.12, `native-maven-plugin` 1.1.21, Avaje Webview 1.0-RC1 (release candidate), GTK 4.22.5, WebKitGTK/JavaScriptCoreGTK 2.54.3 (ABI 6.0), React 19.3.1, Vite 8.4.5. Referencia en `vertical-slice/tauri-ref/`: Tauri 2.13.1 (características por defecto), Rust 1.95.0, GTK 3.24.52, WebKitGTK 2.54.3 (ABI 4.1). CPU AMD Ryzen 5 7235HS.

### Comprobado

El frontend (JS y CSS incrustados en un único HTML, sin servidor HTTP) se carga desde un recurso de Java y llama a Java de forma asíncrona. La autoprueba, igual en JVM y nativo, pasa: promesa resuelta, caracteres no ASCII y comillas, error de Java recibido como rechazo, comando no registrado rechazado, interfaz activa durante 1 s de trabajo en Java y origen sin servidor. No se observó ningún puerto TCP/UDP a la escucha en el árbol de procesos (5 mediciones por modo). No hubo comprobación visual ni capturas.

### Mediciones comparativas

Misma sesión, mismo HTML/React, mismos comandos y misma autoprueba (`src/main/resources/selftest.js`).

| Métrica | Erid nativo | Erid JVM | Tauri 2 release |
|---|---|---|---|
| Arranque hasta el primer fotograma de React, mediana (mín.–máx.), 7 repeticiones | 617 ms (590–670) | 886 ms (830–911) | **517 ms** (507–548) |
| PSS del árbol en reposo a los 10 s, mediana, 5 repeticiones | 327 MiB | 405 MiB | **253 MiB** |
| · proceso principal | 161 MiB | 240 MiB | **83 MiB** |
| · `WebKitWebProcess` | 124 MiB | 124 MiB | 132 MiB |
| · `WebKitNetworkProcess` | 38 MiB | 38 MiB | 38 MiB |
| · `bwrap` + `xdg-dbus-proxy` | 3 MiB | 3 MiB | no aparecen |
| RSS sumado del árbol, mediana | 604 MiB | 683 MiB | **496 MiB** |
| Binario, sin símbolos | 20 056 280 bytes | no aplica (requiere JDK) | **7 226 624 bytes** |
| Binario con `gzip -9` | 6 549 932 bytes | no aplica | **2 526 450 bytes** |
| Compilación limpia, 2 repeticiones | **45–47 s** (`native-image`: 41–42 s) | no medida | 160–164 s |
| Recompilación tras cambiar el backend | unos 45 s (completa) | no medida | **26 s** |
| Autoprueba (6 comprobaciones) | pasa | pasa | pasa |
| Puertos TCP/UDP a la escucha | ninguno | ninguno | ninguno |

**Resultado:** Tauri 2 queda por delante de Erid nativo en arranque (unos 100 ms menos), PSS (74 MiB menos; Erid usa un 29 % más) y tamaño del binario (Erid es 2,8 veces mayor). Erid compila en limpio en menos tiempo; Tauri recompila antes un cambio. Con estos datos no se puede sostener que Erid sea tan ligero como Tauri (criterio de 13, Rendimiento).

**Proceso principal (+78 MiB frente a Tauri), una sola muestra por variante, orientativo:**

| PSS por tipo de mapeo | Erid nativo | Tauri | Diferencia |
|---|---|---|---|
| Bibliotecas gráficas (Mesa, LLVM, Vulkan, GL) | 59 | 24 | +35 |
| Memoria anónima (heaps) | 47 | 20 | +27 |
| Ejecutable propio (código y heap de imagen) | 14 | 5 | +9 |
| Resto | 40 | 34 | +6 |

- Aproximadamente, +35 MiB son de GTK 4/gráficos y +36 MiB de heaps y ejecutable.
- No está separado cuánto de la memoria anónima es de Java y cuánto de GTK.
- Con `GSK_RENDERER=cairo` (una muestra), la parte gráfica de Erid baja de 59 a 43 MiB y su proceso principal de 161 a 145 MiB. No es un ajuste adoptado.

**Diferencias que limitan la comparación:**

- GTK 4 + WebKitGTK 6.0 frente a GTK 3 + WebKitGTK 4.1. El PSS depende además de qué otros procesos compartan esas bibliotecas.
- En Erid, WebKit se ejecuta dentro de `bwrap`; en la ejecución de Tauri no aparece. El aislamiento no es equivalente.
- Origen `about:blank` en Erid (en la fecha de esta comparación) y `tauri://localhost` en Tauri.
- Un solo equipo, cachés calientes y aplicación mínima.

**Método** (`vertical-slice/scripts/measure.py`): arranque desde lanzar el proceso hasta que React avisa al backend tras `requestAnimationFrame`, con la autoprueba activada; memoria desde `smaps_rollup` a los 10 s, sin interacción. Las compilaciones no incluyen descargas ni el frontend. Datos en `vertical-slice/results/`.

**No medido:** CPU, pico bajo carga, latencia del puente, estabilidad prolongada, arranque en frío ni Electron.

Una medición anterior del mismo día, previa a compartir la autoprueba, dio para Erid nativo 609 ms y 340 MiB de PSS; la diferencia da idea de la variación entre sesiones.

### Ajustes necesarios para Native Image (GraalVM CE 25.0.2 + Avaje 1.0-RC1)

| Fallo observado | Ajuste aplicado |
|---|---|
| La compilación rechaza la metadata incluida en el jar: dos retornos/parámetros struct escritos como lista (`["jdouble","jdouble","jdouble","jdouble"]`) | Excluirla con `--exclude-config` y usar una copia completa con esas dos entradas como `struct(jdouble,jdouble,jdouble,jdouble)` |
| `MissingForeignRegistrationError` al arrancar (`gtk_box_new`) | Registrar el downcall `(jint, jint) → void*`, ausente en la metadata de Avaje |
| `Support for Arena.ofShared is not active` al salir de `GtkWebView.run()` | `-H:+UnlockExperimentalVMOptions -H:+SharedArenaSupport` (opción experimental) |

Además, `web/index.html` se declara como recurso en `reachability-metadata.json`. Solo están probadas las rutas de Avaje que usa el slice; otras funciones pueden requerir más metadata. La copia corregida habrá que revisarla en cada cambio de versión de Avaje.

### Límites observados de Avaje 1.0-RC1

- Los bindings son síncronos y se ejecutan en el hilo de la interfaz (leído en el bytecode). El slice usa un único binding que responde al momento, ejecuta el comando en un hilo virtual y resuelve la promesa con `eval`.
- La API pública no da acceso directo al `WebKitWebView`: `nativeWindowPointer()` devuelve la ventana GTK. Registrar un esquema propio en el contexto web de WebKitGTK por FFM es una vía **por validar**.
- La página cargada con `setHTML` queda en el origen `about:blank`. El slice ya no usa `setHTML`: ver «Origen propio», más abajo.
- `onPageLoaded` se notifica dos veces (observado en JVM). Una autoprueba lanzada en la primera notificación no obtuvo respuesta en nativo; ahora la inicia React al estar listo.

### Origen propio `erid://localhost` (Linux)

El slice dejó de usar `about:blank`: carga `erid://localhost/index.html` desde los recursos de Java. Vite genera archivos separados y se eliminó `inline.mjs`. No se modificó `avaje-webview`: `Assets.java` registra el esquema por FFM (`webkit_web_context_register_uri_scheme`) en el contexto web por defecto.

**Comprobado en JVM y Native Image con la autoprueba:** origen `erid://localhost` con `isSecureContext` verdadero; módulos ES separados, incluido `import()` bajo demanda; `fetch` de un asset; 404 para rutas inexistentes, `..` codificado y directorios; `localStorage` persiste entre dos ejecuciones cerradas limpiamente. No hicieron falta los registros `register_uri_scheme_as_secure` ni `_as_cors_enabled` (probado sin ellos).

**Rendimiento nativo con este cambio** (`vertical-slice/results/native-custom-scheme.json`): arranque 623 ms (605–641, 7 repeticiones), PSS 328 MiB (327–331, 5 repeticiones), RSS 606 MiB, sin puertos a la escucha. Sin cambio apreciable respecto a la tabla anterior (617 ms / 327 MiB). La JVM no se volvió a medir.

**Requisito descubierto: identificador único por aplicación.** Sin nombre de programa en GLib, WebKit guardó los datos en la carpeta común `webkitgtk/`; con el mismo origen `erid://localhost`, dos aplicaciones Erid habrían compartido `localStorage`. Llamando a `g_set_prgname(<id>)` antes de crear la ventana, los datos pasan a una carpeta `<id>/`. No se probó con dos aplicaciones a la vez.

**Evidencia sobre Avaje 1.0-RC1:**

- En Linux el esquema propio funciona desde fuera por FFM, porque Avaje crea la vista con `webkit_web_view_new()` y usa el contexto y la sesión por defecto. Es un detalle interno que una versión nueva podría cambiar.
- Desde fuera no se puede elegir la sesión de red ni la carpeta de datos directamente.
- En macOS, `WKWebView` exige registrar el manejador del esquema en la configuración antes de crear la vista, así que **previsiblemente** obligará a modificar Avaje o a usar un adaptador propio. No probado.
- En Windows (WebView2) no se ha investigado.

**Límites actuales:** cada asset se carga entero en memoria; sin rangos HTTP; sin CSP en el slice (el framework ya la aplica, ver más abajo); lista corta de tipos MIME. En el slice no se probó el flujo de desarrollo con Vite (el framework ya lo tiene, ver más abajo).

### Código inicial del framework (`framework/`)

Implementa el diseño aprobado en [`docs/design/webview-api.md`](docs/design/webview-api.md): `webview-api` (sin dependencias ni tipos de Avaje), `webview-avaje` (adaptador para Linux), `webview-demo` y el SDK `framework/js/erid.ts`.

`framework/run-tests.sh` pasa 25 comprobaciones en JVM y en Native Image con las tres formas de cierre (usuario, `close()` y comprobación que lanza una excepción): 6 ejecuciones, sin fallos. No hay puertos a la escucha en ejecución normal. Cubren la cola previa a `ready()`, el orden de los eventos Java → JS, el bloqueo de navegación externa (contra un servidor local que cuenta peticiones) y `CommandException` frente a `internal`. Al quitar el bloqueo, la cola o el reinicio de la cola al recargar, las pruebas fallan.

**Ventana y cola, comprobado:**

- `onCloseRequested` puede vetar o permitir el cierre del usuario (disparado con `gtk_window_close`, la misma señal que el botón); `close()` no lo consulta; si lanza una excepción, la ventana se cierra.
- Tras recargar la página vuelve a haber cola y `onReady` se invoca de nuevo.
- `setTitle` cambia el título de la ventana GTK.
- La cola previa a `ready()` admite 1000 eventos; al llenarse descarta los más antiguos y lo registra una vez.

**Caída al apagar, corregida en el adaptador:** con `SIGTERM` en pleno arranque, la JVM salía mientras GTK seguía dibujando y el proceso podía caer en el controlador de NVIDIA (`SIGFPE` en `libnvidia-glcore`; 1 de 6 intentos). Ahora un gancho de apagado cierra la ventana y espera al bucle de GTK: 0 caídas en 60 intentos en nativo. En JVM se probó después, el 24-12-2026: 24 de 24 salieron con código 143. **Pendiente en el slice**, que también cayó una vez (`SIGABRT`).

**Medición nativa, misma sesión y alternando** (`framework/measure.py`, datos en `framework/results.json`; 7 arranques y 5 medidas de memoria a los 10 s):

| | `webview-demo` | Vertical slice |
|---|---|---|
| Arranque hasta el primer fotograma, mediana (mín.–máx.) | 640 ms (595–690) | 691 ms (650–706) |
| PSS del árbol | 299 MiB | 312 MiB |
| PSS del proceso principal | 140 MiB | 146 MiB |
| Binario | 22,28 MB | 20,25 MB |
| Puertos a la escucha | ninguno | ninguno |

- No se aprecia regresión por la capa `webview-api`.
- No comparar con los 623 ms / 328 MiB de una sesión anterior: el mismo slice da hoy 691 ms / 312 MiB.
- No son la misma aplicación: el slice redibuja cada 100 ms y la demo no; el binario de la demo incluye además el código de sus pruebas, con un servidor HTTP que no se arranca al medir. No se comprobó a qué se deben los 2 MB de diferencia.

**Requisito para cada aplicación:** pasar a `native-image` `--exclude-config .*avaje-webview.*\.jar /META-INF/native-image/.*` hasta que Avaje corrija su metadata; GraalVM no admite esa opción desde una biblioteca. **Retirado con Avaje `1.0-RC2`** (30-12-2026): en Linux, GraalVM CE 25.0.2 acepta la metadata del jar.

**CSP, implementada** (diseño en `docs/design/csp-and-dev-mode.md`):

- Todas las respuestas de `erid://` llevan `ContentSecurity.strict()` por defecto y `X-Content-Type-Options: nosniff`.
- Relajación tipada por recurso (`CONNECT`, `IMAGE`, `FONT`, `MEDIA`, `STYLE`) y origen exacto; los scripts y los marcos siguen bloqueados.
- `framework/run-tests.sh` pasa en JVM y Native Image con las tres formas de cierre: 312 líneas `OK`, 0 fallos. Cada bloqueo exige 0 peticiones y su `securitypolicyviolation`; también se comprueban la relajación de `CONNECT` e `IMAGE` y el rechazo de orígenes peligrosos.
- Control sin la cabecera (sin el intento de vídeo): las comprobaciones de la política fallan y las siete de navegación siguen pasando.

**Hallazgos:**

- Sin la CSP, el intento de cargar el vídeo de prueba rompió el proceso web de WebKit y la ventana dejó de responder. Al devShell le faltan `appsink` y `autoaudiosink` de GStreamer; que esa sea la causa no está confirmado, ni se probó con un vídeo válido. Entonces Erid no detectaba la caída del proceso web; ahora sí (ver «Estado vigente»).
- CSP no admite `[::1]` como origen: hay que ajustarlo en el diseño del modo desarrollo.

**Estado vigente del framework** (24-12-2026):

- La aplicación debe llamar a `System.exit(0)` tras `Erid.run`, cierre quien cierre la ventana (**decisión aprobada**). Sin ello el proceso puede abortar o colgarse al salir; la mitigación es frágil ([detalle](docs/design/webview-api.md#salida-del-proceso-provisional)).
- Al cerrar se espera hasta 5 s a los comandos en curso; `Window.isClosed()` les avisa. No se interrumpen hilos. `System.exit` desde `onReady`, `onCloseRequested` o un comando tarda ~5 s.
- `AssetLoader` corre en un hilo virtual por petición y debe ser seguro entre hilos. Como mucho 8 cargas a la vez por página (503 tras 30 s sin que se libere ningún hueco; al navegar, recargar o caer el proceso web hay 8 nuevos) y cada cuerpo se lee entero en memoria.
- Si cae el proceso web, la página se recarga una vez; a la segunda en 30 s la ventana se cierra. El estado no guardado de la página se pierde.
- Pruebas: `framework/run-tests.sh` (ventana y unitarias) y `mvn test` (solo unitarias). En NixOS con 2.54.3: 1230 `OK` y 0 fallos. En Ubuntu 24.04 con 2.52.6, sobre `1770fb9`: JVM 690 y Native Image 1230, sin fallos (runs `51664979068` y `51664976671`). La CI de `main` sobre `cc721e1` (run `51668086381`) pasó, con el job nativo en 7 min 39 s. Con las correcciones de la cuarta auditoría, 1239 `OK` y 0 fallos en NixOS y en Ubuntu (run `51678412569`, sobre `7bf19ed`): salidas `exit` y `exit-user` limpias con `System.exit(0)` (8 de 8 en JVM, 2 de 2 en nativo) y 60 assets de 8 MB completos con un pico de ~1,5–1,6 GB. El job nativo tardó 8 min 51 s, frente a 7 min 39 s, en línea con los escenarios nuevos. Con las correcciones de la quinta auditoría, en NixOS: 1258 `OK` y 0 fallos; sin `System.exit(0)`, `exit` y `exit-user` abortan 8 de 8 en la JVM (**el cierre por el usuario también aborta en 2.54.3**; antes lo ocultaba un `emit` previo). En Ubuntu (run `51687657016`, sobre `43c72ee`): 1258 `OK` y 0 fallos; el control negativo da `134` a la primera (run `51691103700`, sobre `6ccf8ce`).
- Límites del tope de cargas: las de páginas anteriores que no retornan conservan hilo y memoria, y una petición cancelada en la misma página no se detecta.

**Auditorías** (hallazgos, correcciones y mediciones de cada una): [`4608ca8`](docs/audits/audit-4608ca8.md), [`901d6a6`](docs/audits/audit-901d6a6.md), [`c1ddfed`](docs/audits/audit-c1ddfed.md), [`cc721e1`](docs/audits/audit-cc721e1.md) y [`c0a60ab`](docs/audits/audit-c0a60ab.md). Recomendación vigente (hallazgo 11): antes de fusionar cambios en FFM o en la metadata de GraalVM, lanzar `workflow_dispatch`, porque el job `native` no corre en los PR.

**Corte `v0.1.0-alpha.1`** (25-12-2026): preparado en el PR #10, sobre `89c41f3` (incluye `437049b`); la versión se subió en el PR #9. Al registrarlo aún no había tag ni release; se publicaron después, sobre `c826b1b` (la sexta auditoría, abajo, ya parte de él). Firmas en [`SECURITY.md`](SECURITY.md).

- CI sobre `89c41f3`: JVM 833 `OK` y 0 fallos (runs `51863471273`, del PR, y `51863469563`, manual); Native Image 1258 `OK` y 0 fallos (run `51863469563`). En NixOS: 1258 `OK` y 0 fallos con `sh` y con `dash`, y `exit-control.sh` da `134` a la primera en `exit` y `exit-user`. El bloque «Sin Nix» del README se probó en NixOS dentro del devShell (711 `OK`), no con los paquetes de Fedora.
- Fedora 45 sobre `437049b` (sin Nix, librerías nativas, Wayland, SELinux `Enforcing`): `run-tests.sh --jvm` 583 `OK` y 0 fallos en `fw-jvm-*.log`, `exit-control.sh` `134` (2555 y 2443 ms), `ausearch` sin denegaciones AVC y cierre con el botón × con código 0. Sin probar Native Image ni `env.sh`: el instalador de Nix 2.36.1 falla por `NixOS/nix#2374`.
- Kali Rolling (X11, `llvmpipe`): sobre `401b8d5`, 120 unitarias y 583 `OK` sin fallos en JVM (`Sandboxed.WebProcess` activo), y `exit-control.sh` reprodujo un cuelgue inmune a `SIGTERM` (48 min 46 s) y el aborto `134` (3061 y 3242 ms). Sobre `437049b`, `env.sh` funciona sin `NIX_CONFIG` y el cierre interactivo da código 0; no se envió `WM_DELETE_WINDOW` de forma explícita. Sin probar Native Image.
- Límite menor: en X11, si la ventana se destruye desde fuera (`XDestroyWindow`, `xdotool windowclose`), la JVM sigue viva hasta `SIGTERM` (143), con avisos `gtk_native_unrealize` y `verify_priv_unrealized`.

**Sexta auditoría** (25-12-2026, sobre `v0.1.0-alpha.1`, `c826b1b`); correcciones publicadas en `v0.1.0-alpha.2` (PR #11):

- **#24 (privacidad, medio):** Avaje activa `javascript-can-access-clipboard` y la página podía leer el portapapeles, también sin gesto del usuario (`execCommand("paste")`; reproducido aquí). **Decisión aprobada:** bloquearlo siempre en `alpha.2`, sin API nueva; el permiso opcional llegará con los permisos por comando. Se desactiva antes de la primera carga. Escribir sin gesto queda también bloqueado; con gesto, incluido un manejador de eventos de Java, sigue permitido. Validación a mano posterior en el corte `v0.1.0-alpha.2`, abajo.
- **#25 (menor):** el tope de 8 cargas es por página, sin tope global entre recargas rápidas (128 simultáneas en la auditoría). **Decisión aprobada:** no cambiarlo ahora, para no reintroducir el #21; documentado en el README.
- **#26 (menor):** versión y metadatos. Se sube a `0.1.0-alpha.2`, se declara Apache-2.0 en `framework/pom.xml` y los scripts leen la versión de ahí.
- **Encontrado al probar el #24, corregido en el mismo PR:** los `<script>` clásicos (sin `type="module"`) no se ejecutaban en `erid://`. Las respuestas fijaban el tipo en WebKit, que basta para los módulos, pero no enviaban la cabecera `Content-Type`, que es lo que mira con `nosniff` para un script clásico.
- **Sin cambios en `alpha.2`:** según la documentación de WebKitGTK, el bloqueo del puntero se concede por defecto (los demás permisos revisados se deniegan); Erid no conecta `permission-request`. No probado.

**Corte `v0.1.0-alpha.2`** (26-12-2026): PR #11 fusionado en `main` (`b8a5759`), tag anotado y firmado y Pre-release en GitHub, sin binarios. En las notas de `v0.1.0-alpha.1` se añadió al principio que queda reemplazada por el fallo del portapapeles (#24); su tag no se movió.

- CI de `main` sobre `b8a5759` (run `51922360256`): JVM 963 `OK` y Native Image 1513 `OK`, 0 fallos.
- Fedora 45 sobre `296bd49` (Wayland, SELinux `Enforcing`, sin Nix, `webkitgtk6.0-2.54.5`, `gtk4-4.24.2`): `run-tests.sh --jvm` 711 `OK` y 0 fallos en `fw-jvm-*.log`; `ERID_SCENARIO=clipboard` rechazó las tres lecturas al cargar y con un clic; Ctrl+C y Ctrl+V, también hacia fuera de la demo; cierre con × con código 0; `ausearch` sin denegaciones AVC.
- Kali Linux sobre `296bd49` (X11, con Nix): `run-tests.sh --jvm` en solitario 711 `OK` y 0 fallos; el mismo bloqueo en las tres lecturas; Ctrl+C y Ctrl+V; cierre con código 0. WebKitGTK 2.54.3, el del devShell de Nix.
- La escritura sin gesto se comprobó con las pruebas automáticas, no a mano: el escenario manual solo prueba lecturas.
- **Las pruebas usan el portapapeles del sistema:** una corrida de Kali simultánea con la de Fedora falló en `return` y `stuck`, al cruzarse los textos de prueba a través de `spice-vdagent`, que comparte el portapapeles entre las máquinas virtuales.
- Sin probar: el menú contextual «Pegar», el bloqueo del puntero, Native Image en Fedora y Kali, `env.sh` en Fedora (`NixOS/nix#2374`) y una GPU real.

**Avaje `1.0-RC2`** (PR #14, fusionado en `main` como `def38d7`; validado sobre `04af091`):

- CI (`workflow_dispatch`, run `52867443265`): Native Image 1513 `OK` y JVM 963 `OK`, 0 `FALLO`; el registro no contiene `MissingForeignRegistrationError` ni `LinuxAssets`.
- Fedora 44 (Wayland, SELinux `Enforcing`, sin Nix, `webkitgtk6.0` 2.52.1, OpenJDK 25.0.2+10, `spice-vdagent` activo), primera corrida de `run-tests.sh --jvm` sobre `04af091`: 812 `OK` y **31 `FALLO`** (24 controles positivos de portapapeles, 2 del cierre `return` con 2 consultas y 5 de «código de salida 1»). Los controles negativos del portapapeles y el modo desarrollo pasaron.
- En la misma máquina, `ERID_SELF_TEST=return` aislado: código 0, cierre con 1 consulta, 0 `FALLO`. Sin tocar teclado ni ratón, la batería completa dio 840 `OK` y 0 `FALLO` con `main` (`13957fc`, `1.0-RC1`) y al repetirla con `04af091`. **Los 31 `FALLO` no se reprodujeron y su causa no está confirmada.**
- Demo manual en Fedora: las tres lecturas del portapapeles rechazadas, Ctrl+C y Ctrl+V, cierre con × con código 0. `ausearch -m avc -ts recent`: `<no matches>`.
- Kali Rolling 2026.3 (X11, Nix, `webkitgtk-6.0` 2.54.3): `run-tests.sh --jvm` 840 `OK` y 0 `FALLO`; la misma demo manual, sin fallos.
- Sin probar: Debian 13.
- **Procedencia del jar** (01-01-2027): `avaje-webview-1.0-RC2.jar`, descargado de Maven Central, SHA-256 `c5b70e5960ef5e48e88d490236bd358e951d1befee0bc7332967df29b98c8a22`. Su SHA-1 coincide con el `.sha1` publicado; existe un `.asc`, **sin verificar** (no hay `gpg`). El repositorio de Avaje no tiene tag `1.0-RC2`; la séptima auditoría señala el commit `47cc857` (`47cc857316455fff308d800b13183f962d0b9799`, con mensaje `1.0-RC2`). **Sin comprobar** que compilar ese commit reproduzca el jar.

**ADR 0003, PR 3** (PR #16, fusionado en `main` como `af4d776`; validado a mano sobre `4f5f4f5`, con el mismo árbol de archivos):

- CI de `main` sobre `af4d776` (run `52998774715`): Native Image 1934 `OK` y JVM 1436 `OK`, 0 `FALLO`.
- Fedora 44 (Wayland, SELinux `Enforcing`, sin Nix, `webkitgtk6.0-2.52.1-1.fc44`): `run-tests.sh --jvm` 1138 `OK` y 0 `FALLO`. Demo manual: lecturas del portapapeles bloqueadas al cargar y con un clic; Ctrl+V y Ctrl+C en ambos sentidos; geolocalización con `error 1` y bloqueo del puntero con `WrongDocumentError`, ambos con línea `permiso denegado`; cierre con × con código 0; ninguna denegación AVC de Erid. No se conservó la salida literal y las notificaciones no tienen desglose individual.
- Kali Rolling (X11, Nix, `webkitgtk-6.0` 2.54.3): `run-tests.sh --jvm` 1138 `OK` y 0 `FALLO`. Demo manual: se deniegan el portapapeles, el puntero, la geolocalización y las notificaciones; con un clic, leer el portapapeles emite `WebKitClipboardPermissionRequest`; cierre con × con código 0. Ctrl+V y Ctrl+C no se confirmaron en esa pasada.
- Sin probar: Native Image en Fedora y Kali, cámara y micrófono, y la redirección de `devServer` hacia fuera.

**Corte `v0.1.0-alpha.3`** (31-12-2026): PR #17 fusionado en `main` como `0742f7b8ce0b0cc4e585b6590ce8e99175c5e73e`.

- CI de `main` sobre `0742f7b` (run `53011507929`): JVM 1436 `OK` y Native Image 1934 `OK`, 0 `FALLO`.
- Tag anotado y firmado `v0.1.0-alpha.3` (objeto `eb3a2e4`, sobre `0742f7b`), verificado en local con `git tag -v` y en GitHub (`verified: true`, `reason: valid`).
- Cambia la clave de firma: este tag usa `SHA256:rMTXZpXB13gruDfNSNpwSCm5j09gLehQEtBNk6IzEX8`; `v0.1.0-alpha.1` y `v0.1.0-alpha.2` usaron `SHA256:Cq/qpvwmtG/z4onIMuqmhK9CMmsNm6ATTES1NeGHCaI`.
- [Pre-release en GitHub](https://github.com/erid-apps/erid/releases/tag/v0.1.0-alpha.3), sin artefactos; ninguna Release está marcada como *latest*.
- Fedora 44 y Kali no se repitieron: valen las validaciones del PR #16, de arriba.

**Pendiente:**

- Resolver la salida del proceso dentro del adaptador.
- Avisar a la aplicación de un cierre por caída del proceso web (v0.2).
- Probar los pasos del README desde cero con Nix.
- Repetir la medición de `framework/results.json` y fijar el umbral de PSS.
- Revisar el ADR 0002 el 20-01-2027 (respondido el 25-12-2026 con `1.0-RC2`; ver la actualización del ADR).
- Pedir al mantenedor de `avaje-webview` el tag `1.0-RC2`.

**CI con GitHub Actions** (24-12-2026, `.github/workflows/ci.yml`, PR #1):

- `jvm`: en cada PR a `main`, push a `main` y ejecución manual. `native`: solo en push a `main` y ejecución manual.
- Ubuntu 24.04, WebKitGTK 2.52.6, Xvfb; GraalVM CE 25.0.2 en `native`. Las acciones van fijadas por commit.
- Primera validación en el PR, con un commit temporal para ejecutar `native` (retirado después): `jvm` 395 líneas `OK` y 0 fallos (2 min 42 s); `native` 747 y 0 (5 min 12 s).
- La primera ejecución partió sin caché: las dependencias de Maven y pnpm se descargan desde cero. **Sin probar desde cero: los pasos del README con Nix.**
- `run-tests.sh` admite `--jvm` y `ERID_ONLINE=1`; sin ellos trabaja sin red.

**Modo desarrollo, implementado** (solo JVM):

- `Application.devServer(URI)` acepta únicamente `http://localhost:<puerto>` o `http://127.0.0.1:<puerto>`, sin ruta. La navegación queda limitada a ese origen y no se sirven los assets. En Native Image, `Erid.run` falla antes de abrir la ventana.
- Vite pone la CSP: `vite.config.ts` la envía con `server.headers`, usa puerto estricto, escucha en `localhost` y genera un nonce por arranque (`html.cspNonce`). Es compatible con HMR y Fast Refresh de React (el componente conserva su estado, sin recargar) **sin `'unsafe-inline'`**: un script o estilo en línea sin nonce falla igual que en producción.
- `framework/run-tests.sh` pasa: 340 líneas `OK`, 0 fallos, con una ejecución en JVM contra Vite 8.4.5 y la comprobación de que el binario nativo rechaza `devServer`.
- Control sin las cabeceras de Vite: fallan las cinco comprobaciones de la política; HMR y el bloqueo de navegación siguen pasando.
- La demo se arranca con Vite en marcha y `ERID_DEV_SERVER=http://localhost:5173`. Esa variable la lee la demo, no Erid.
- **Riesgo:** si una aplicación relaja su CSP en Java, debe repetirlo a mano en `vite.config.ts` y pueden desincronizarse. Candidato a que lo genere la CLI en Fase 2 (por decidir).
- **Cerrado después, el mismo día:** el modo desarrollo se prueba con `localhost` y con `127.0.0.1` (`ERID_VITE_HOST` en `vite.config.ts`), incluidos HMR de CSS, el aviso de errores de Vite con sus estilos y sin violar la política, y la recarga de página (cola, `onReady` y política siguen activos). `run-tests.sh` pasa con 369 líneas `OK` y 0 fallos.

**Sin probar en la página (CSP de producción):** relajación de `FONT`, `MEDIA` y `STYLE` (solo la cabecera generada), `allowInlineStyles` y workers.

**Límites actuales:**

- Un evento emitido durante una recarga, antes de que cargue la página nueva, puede perderse.
- Los assets se cargan enteros en memoria.

### Distribución

El binario está enlazado dinámicamente contra la glibc del flake y carga GTK y WebKitGTK en ejecución. Fuera del shell de Nix (sin `LD_LIBRARY_PATH`) falla con `Can't load library: libglib-2.0.so.0`. Su intérprete y `RUNPATH` contienen rutas de `/nix/store` y de la carpeta de compilación. **No es distribuible tal cual**; el empaquetado sigue pendiente.

---

# 4. Libertad del desarrollador

## 4.1. Frontend

**PROPUESTA:** el framework debe ser agnóstico al framework UI, usando una interfaz de salida basada en assets web compilados.

- Primera plantilla oficial: React + TypeScript + Vite.
- Posibles frontends posteriores: Vue, Svelte, Solid, vanilla u otro que produzca HTML/CSS/JS estáticos.
- Vite es una integración inicial conveniente, no debe ser una dependencia conceptual obligatoria del runtime.
- El frontend no debe requerir Node.js en la aplicación final.

## 4.2. Gestores frontend

**PROPUESTA:** soportar npm y pnpm desde una primera fase del Developer Experience.

- npm viene con Node.js.
- pnpm se instala o selecciona bajo demanda.
- Detectar `packageManager` en `package.json` cuando exista y contrastarlo con lockfiles.
- No instalar npm y pnpm simultáneamente por defecto.
- Yarn, Bun y Deno quedan para fases posteriores.
- Un frontend ya compilado podría no requerir Node.js durante empaquetado, si el proyecto no necesita reconstruirlo.

La CLI no debe reemplazar npm/pnpm ni gestionar el árbol de dependencias JavaScript por su cuenta.

## 4.3. Backend y build tools Java

**PROPUESTA:** aceptar proyectos de aplicación basados en Maven o Gradle.

- La aplicación elige Maven o Gradle.
- Usar Maven Wrapper (`mvnw`) o Gradle Wrapper (`gradlew`) para fijar la versión de build.
- Integrar Native Build Tools oficiales para Maven/Gradle cuando sea posible.
- La CLI coordina los comandos; no debe duplicar el sistema de build.
- El repositorio del propio framework debería elegir un solo build system al inicio. No mantener dos builds completos del framework salvo necesidad demostrada.

## 4.4. Bibliotecas Java

Se permitirán bibliotecas Java habituales siempre que sean compatibles con Native Image o dispongan de metadatos/configuración necesarios.

No se debe prometer que todas las bibliotecas JVM funcionarán sin cambios en Native Image.

No habrá obligación de utilizar Spring. Las integraciones con Spring/Micronaut/Quarkus podrían ser adaptadores opcionales posteriores.

---

# 5. Componentes del framework

La siguiente lista es un mapa de alcance propuesto, no una lista de funcionalidades ya implementadas.

## 5.1. P0 — mínimo necesario para la primera versión

| Componente | Responsabilidad |
|---|---|
| `core` | Estado y ciclo de vida de la aplicación. |
| `runtime` | Arranque y coordinación del backend Java. |
| `webview-api` | Interfaz abstracta del motor. |
| `webview-avaje` | Adaptador inicial candidato. |
| `bridge` | Comunicación Java ↔ JavaScript, correlación de requests y respuestas. |
| `serializer` | Serialización/deserialización y manejo de errores. |
| `command-registry` | Registro explícito de comandos accesibles desde el frontend. |
| `codegen` | Generación de registros y contratos TypeScript durante build-time. |
| `asset-loader` | Carga de recursos locales con MIME, rutas y origen seguros. |
| `permissions` | Permisos/capacidades con denegación por defecto. |
| `config` | Configuración declarativa por proyecto y ventana. |
| `cli` | Inicializar, diagnosticar, desarrollar, compilar y empaquetar. |
| `toolchain-manager` | Gestionar herramientas del framework bajo demanda. |
| `build-orchestrator` | Coordinar frontend, Maven/Gradle y Native Image. |
| `bundler` | Preparar distribución de la aplicación. |

## 5.2. P1 — APIs de escritorio posteriores al primer vertical slice

- Ventanas y ventanas múltiples.
- Diálogos nativos.
- Sistema de archivos con permisos y scopes.
- Portapapeles.
- Notificaciones.
- Menús.
- System tray.
- Atajos de teclado.
- Gestión de procesos externos controlada.
- Eventos nativos.

Estas funciones deberían ser módulos/plugins, no dependencias obligatorias del core.

## 5.3. P2 — fuera del MVP

- Actualizaciones automáticas de aplicaciones.
- Deep links.
- Inicio automático.
- Asociaciones de archivos.
- Integraciones avanzadas con servicios del sistema.
- Herramientas de diagnóstico visual.
- Plugins descargables dinámicamente.
- Android/iOS.
- Integraciones empresariales.

## 5.4. Plugins y Native Image

No asumir que se podrán descargar archivos JAR e incorporarlos dinámicamente a una aplicación Native Image en ejecución.

**PROPUESTA:** plugins compilados junto con la aplicación como dependencias del build y registrados explícitamente o mediante generación de código. Un sistema dinámico de extensiones externas se podría investigar después, pero no es parte del primer modelo.

---

# 6. CLI y experiencia de desarrollo

## 6.1. Principio de la CLI

La CLI debe ser un **orquestador de herramientas existentes**, no un reemplazo de Maven, Gradle, npm, pnpm, APT, DNF, Pacman o Nix.

El proyecto y el repositorio se llaman **Erid** (ADR 0001). El `jweb` de esta y otras secciones es un marcador provisional anterior; el nombre de la CLI sigue pendiente.

## 6.2. Comandos propuestos

| Comando | Responsabilidad | Alcance |
|---|---|---|
| `--version` | Mostrar versión de CLI. | P0 |
| `init` | Crear un proyecto a partir de una plantilla. | P0 |
| `doctor` | Diagnosticar SO, arquitectura, toolchains y bibliotecas. No modifica el sistema. | P0 |
| `setup` | Preparar toolchains administradas por la CLI. | P0 |
| `dev` | Ejecutar el frontend con su dev server y el backend en modo desarrollo. | P0 |
| `build` | Construir frontend y backend. | P0 |
| `package` | Generar ejecutable/distribución nativa para el host. | P0 |
| `clean` | Limpiar outputs generados sin borrar fuentes. | P0 |
| `self-update` | Actualizar la CLI. | Posterior |
| `uninstall` | Desinstalar CLI y toolchains administradas, con selección explícita. | Posterior |
| `ci init` | Generar workflow de CI por plataforma. | Posterior al primer build local |
| `plugin` | Crear/gestionar plugin. | Posterior |

## 6.3. Responsabilidades internas de la CLI

- `Project Manager`: leer configuración y estructura del proyecto.
- `Environment Detector`: sistema operativo, arquitectura, toolchains y bibliotecas.
- `Toolchain Manager`: descargar/seleccionar JDK/GraalVM y Node cuando sean necesarios.
- `Build Tool Adapter`: ejecutar Maven Wrapper o Gradle Wrapper.
- `Package Manager Adapter`: ejecutar npm o pnpm.
- `Dependency Resolver`: identificar dependencias nativas faltantes y mostrar solución por sistema.
- `Build Orchestrator`: coordinar frontend y backend.
- `Cache Manager`: evitar descargas repetidas.
- `Installer/Updater`: instalar y actualizar la CLI de manera verificable.

## 6.4. Modo de desarrollo vs producción

**PROPUESTA:** separar claramente ambos modos.

### Desarrollo (`dev`)

- Puede usar JDK 25 convencional para iteración más rápida.
- Usa Node.js si el frontend necesita Vite u otra herramienta.
- Usa npm o pnpm según el proyecto.
- Puede utilizar el dev server de Vite y HMR.
- No debería exigir que el usuario instale Visual Studio Build Tools/GCC/Xcode solo para abrir una aplicación en modo desarrollo, salvo que el propio adaptador o dependencia lo requiera.

### Producción (`package`)

- Compila el frontend a assets.
- Utiliza GraalVM Native Image.
- Requiere el toolchain nativo del sistema/runner.
- Produce ejecutable nativo y paquete correspondiente.
- No distribuye Node.js ni exige una JVM externa al usuario final.

La separación exacta de runtime JVM de desarrollo y Native Image de producción debe validarse con el prototipo y Avaje Webview.

---

# 7. Instalación del framework y gestión de herramientas — Fase 2 (Post-MVP)

> **FASE 2 (POST-MVP): todo el bloque 7** ([ADR 0001](docs/adr/0001-close-tuf-poc-and-prioritize-core-mvp.md), 23-12-2026).
> CLI, instalador, gestor de toolchains, catálogo, TUF y reanudación con `ETag` fuerte + `If-Range` no bloquean la v0.1.
> Donde estas secciones dicen «MVP», debe leerse Fase 2. Su contenido y las aprobaciones se conservan como especificación para entonces.

La facilidad de instalación es un requisito central, debido a la fricción observada por el usuario en otros toolchains como Flutter.

## 7.1. Principios — Fase 2 (Post-MVP)

- Instalar solo lo necesario para la tarea seleccionada.
- No exigir IDEs.
- No exigir Android Studio.
- No exigir el IDE completo de Visual Studio.
- No exigir .NET.
- No pedir que Java esté instalado para ejecutar la CLI.
- No modificar `PATH`, `JAVA_HOME` u otros perfiles de shell sin informar y obtener consentimiento.
- No ejecutar comandos administrativos silenciosamente.
- Detectar y reutilizar instalaciones compatibles existentes.
- Descargar herramientas faltantes bajo demanda.
- Verificar integridad/autenticidad de artefactos.
- Mantener toolchains separadas de las instalaciones globales.

## 7.2. CLI autónoma — Fase 2 (Post-MVP)

**PROPUESTA:** distribuir la CLI como binario nativo independiente para Windows, Linux y macOS. Puede implementarse en Java y compilarse con Native Image, pero debe probarse si el tamaño, arranque y portabilidad son adecuados. No está decidido el lenguaje de implementación.

La CLI no debe requerir un JDK externo para ejecutarse.

## 7.3. Linux — Fase 2 (Post-MVP)

### Método principal propuesto: Bash bootstrapper + binario nativo

- `install.sh` es un bootstrapper pequeño que detecta OS/arquitectura, descarga la CLI y verifica el artefacto.
- Toda la lógica del gestor vive en el binario `jweb` (nombre provisional), no en el script Bash.
- Instalación por usuario, sin `sudo` por defecto.
- Ubicación según XDG Base Directory Specification.
- Si `~/.local/bin` u otra ruta elegida no está en `PATH`, mostrar instrucciones para el shell detectado; no modificar archivos de configuración del shell sin permiso.
- Distribuir también un archivo comprimido/binario para instalación manual.

### Ubicaciones XDG propuestas

Respetar variables XDG cuando estén definidas. Ubicaciones por defecto aproximadas:

```text
$XDG_BIN_HOME (si se define) o ~/.local/bin/jweb
$XDG_DATA_HOME/jweb/toolchains/
$XDG_CONFIG_HOME/jweb/config.toml
$XDG_CACHE_HOME/jweb/
$XDG_STATE_HOME/jweb/
```

`XDG_BIN_HOME` no forma parte del conjunto clásico de variables base de XDG; si se utiliza, debe tratarse como extensión propia. Alternativamente, usar `~/.local/bin` como ubicación simple y documentada.

### Flatpak

**No recomendado como método principal de instalación de la CLI.**

Flatpak aplica aislamiento de archivos, red, procesos y dispositivos. Una CLI de desarrollo necesita acceder a proyectos arbitrarios, toolchains del host y procesos externos. Se pueden conceder permisos, pero eso aumenta la complejidad y reduce el beneficio del sandbox.

**Posible uso posterior:** Flatpak como formato de distribución de aplicaciones creadas con el framework, no como requisito para instalar el entorno de desarrollo.

### No mantener un instalador por cada distribución en el MVP

Para reducir mantenimiento:

- No crear desde el inicio scripts completos separados para Debian, Ubuntu, Fedora, Arch, openSUSE, etc.
- `doctor` detecta bibliotecas y toolchains y reporta las dependencias faltantes.
- Puede mostrar instrucciones/paquetes equivalentes para las distribuciones oficialmente probadas.
- La reparación automática de dependencias del sistema debe ser opt-in y de alcance limitado.
- No ejecutar `sudo apt`, `dnf`, `pacman` o comandos equivalentes sin autorización explícita.

### Nix/NixOS

**PROPUESTA:** ofrecer un `flake.nix`/devShell opcional como integración de primera clase para usuarios de Nix.

La flake podría declarar JDK/GraalVM, Node, utilidades de build y dependencias de WebView disponibles en nixpkgs. Debe probarse en NixOS y no convertirse en requisito para otras distribuciones.

### Dependencias Linux que deben detectarse

- Para Avaje Webview: GTK4, WebKitGTK 6.0 y JavaScriptCoreGTK 6.0.
- Para Native Image: GCC, headers de libc/glibc, zlib y posibles bibliotecas adicionales según distribución.

No asumir que los nombres de paquetes son idénticos en todas las distribuciones.

## 7.4. Windows — Fase 2 (Post-MVP)

**PROPUESTA:** binario autónomo e instalación por usuario; WinGet como canal complementario cuando haya releases estables.

- La CLI no necesita Java externo.
- Desarrollo no debería exigir MSVC solo por instalar la CLI.
- Para Native Image local se necesita Microsoft Visual C++/MSVC y Windows SDK. Visual Studio Build Tools es suficiente; no es obligatorio instalar Visual Studio IDE completo.
- No se exige .NET.
- WebView2 Runtime debe detectarse. No asumir que Edge instalado implica que todos los equipos tienen el runtime en el estado esperado.
- Preferir Evergreen WebView2 para la distribución general, salvo necesidad justificada de Fixed Version.

## 7.5. macOS — Fase 2 (Post-MVP)

**PROPUESTA:** archivo de distribución/instalación por usuario; Homebrew como canal complementario posterior.

- WKWebView viene con macOS.
- Native Image requiere Xcode Command Line Tools.
- No exigir Xcode IDE completo si las herramientas de línea de comandos bastan.
- No declarar compatibilidad por arquitectura antes de validar GraalVM, Native Image y WebView.

**Riesgo conocido:** la documentación actual de Oracle GraalVM JDK 25 indica soporte macOS AArch64 y retirada de macOS x64 en esa distribución. El soporte de Mac Intel queda pendiente de investigar con otras distribuciones compatibles.

## 7.6. Toolchains gestionadas — Fase 2 (Post-MVP)

**PROPUESTA:** caché local por usuario y versión, aislada de instalaciones globales.

- GraalVM/JDK: descargar solo cuando el usuario lo necesite y no haya instalación compatible.
- Node.js: descargar solo si el proyecto usa toolchain frontend que lo requiera.
- npm: viene con Node.js.
- pnpm: descargar/activar solo si el proyecto lo selecciona.
- Maven/Gradle: usar wrappers, no instalar globalmente por obligación.


## 7.7. Tamaño de instalación y consumo de recursos — pendiente de definición — Fase 2 (Post-MVP)

**INTENCIÓN CONFIRMADA:** la facilidad de instalación es importante, pero el tamaño ocupado y el consumo de recursos del instalador/CLI/entorno también serán limitantes del proyecto. El usuario no ha definido todavía cifras ni umbrales y no cuenta con experiencias técnicas previas que permitan fijarlos con fundamento.

**ESTADO:** requisito reconocido; presupuesto cuantitativo pendiente. Debe refinarse y aprobarse antes de implementar el instalador y el gestor de toolchains. No inventar límites de MB, GB, RAM, CPU o tiempo.

No tratar "peso" como una sola métrica. Separar, como mínimo:

1. **Bootstrapper:** bytes descargados por `install.sh` u otro instalador inicial.
2. **CLI instalada:** tamaño comprimido de distribución y espacio ocupado una vez instalada.
3. **Instalación mínima:** espacio ocupado cuando solo se instala la CLI, sin toolchains.
4. **Entorno de desarrollo:** tamaño descargado y espacio instalado de JDK/GraalVM, Node, package managers, wrappers y dependencias del proyecto.
5. **Entorno de empaquetado:** incremento de almacenamiento cuando se añade Native Image y sus herramientas auxiliares.
6. **Espacio temporal máximo:** espacio requerido durante descarga, extracción, compilación y reemplazo/actualización. El archivo comprimido y la carpeta extraída pueden coexistir temporalmente.
7. **Consumo de CLI:** memoria, CPU y tiempo para `--version`, `doctor`, `setup`, `init`, `dev`, `build` y `package`.
8. **Consumo de compilación:** RAM, CPU, paralelismo y duración de Native Image. Es distinto del consumo de la CLI en reposo.
9. **Caché acumulada:** crecimiento al mantener varias versiones/proyectos y política para limpiar versiones que ya no se usan.

El tamaño de distribución de una aplicación final y su consumo en ejecución pertenecen a los benchmarks del framework y deben mantenerse separados del presupuesto del instalador.

Existe una primera línea base de tamaños reales en la sección 7.11. Los datos revelan que la descarga de GraalVM Community 25i6 Linux x64 ronda 302 MB, Node 24.24 Linux x64 32 MB, Maven 3.10.3 9 MB y Gradle 9.9.4 BIN 128.81 MB. Son artefactos de versiones concretas; sus subtotales son parciales y no fijan límites. La sección 7.11 distingue estas cifras de espacio instalado y de los costes no medidos. La sección 7.12 amplía el modelo con la coexistencia de archivo comprimido, staging, versión anterior, temporales de Native Image y cachés de gestores. Los tamaños extraídos y los picos de actualización/compilación continúan sin medición.

### Principios de diseño propuestos para reducir el coste

- Instalar la CLI sin descargar automáticamente JDK/GraalVM, Node ni todas las dependencias nativas.
- Descargar toolchains bajo demanda y según el perfil/tarea del proyecto.
- Reutilizar toolchains compatibles existentes cuando el usuario lo autorice.
- Evitar duplicar una misma versión/arquitectura de toolchain en proyectos distintos; mantener una caché compartida controlada.
- No instalar npm por separado de Node; no instalar pnpm si el proyecto usa npm.
- No exigir Node para proyectos que ya proporcionan assets frontend compilados.
- No exigir GraalVM Native Image ni compilador C/C++ para `doctor` o para el modo de desarrollo JVM, salvo que una integración concreta lo requiera.
- No mantener un daemon o agente de fondo permanente como requisito de la CLI inicial.
- No actualizar ni eliminar toolchains automáticamente sin una política explícita; no borrar versiones que estén referenciadas por proyectos.
- Permitir limpieza explícita de cachés y toolchains, mostrando previamente qué se eliminará.
- Permitir limitar CPU/memoria/paralelismo de Native Image; los valores predeterminados deben decidirse mediante pruebas y no asumirse.
- Mostrar el tamaño estimado de las descargas y el espacio requerido antes de iniciar una instalación grande, cuando los metadatos lo permitan.

### Perfiles de preparación propuestos — todavía no aprobados

| Perfil | Contenido conceptual | Cuándo se requiere |
|---|---|---|
| `cli-only` | CLI y configuración mínima. | Instalación inicial. |
| `development` | JDK compatible y herramientas frontend solo si el proyecto las requiere. | `dev` / desarrollo. |
| `native-package` | GraalVM Native Image y verificación del toolchain nativo del host. | `package` / distribución nativa. |

Los nombres y el comportamiento de estos perfiles no están aprobados. Su propósito es evitar una instalación monolítica y permitir medir el coste incremental de cada capacidad.

### Presupuesto de recursos que deberá definirse antes de implementar

Por cada OS/arquitectura soportados, recopilar:

- bytes descargados en instalación CLI-only, desarrollo y empaquetado;
- espacio instalado después de cada perfil;
- espacio temporal máximo durante instalación/actualización;
- RAM máxima y media, CPU y tiempo por comando;
- volumen de caché después de una secuencia de proyectos representativa;
- comportamiento con poca RAM, poco espacio libre, red lenta/interrumpida y herramientas preinstaladas.

Los umbrales de aceptación deben fijarse después de obtener una línea base de prototipos y tamaños reales. El instalador no puede declararse "ligero" solamente porque el bootstrapper Bash sea pequeño.

## 7.8. Recursos de Native Image durante la compilación — Fase 2 (Post-MVP)

**RIESGO TÉCNICO DOCUMENTADO:** el proceso `native-image` es una compilación intensiva y su constructor se ejecuta sobre una JVM. La documentación oficial describe configuración de memoria y paralelismo; el límite de heap no equivale necesariamente al RSS real, por lo que recomienda observar el pico RSS reportado al finalizar la compilación.

La documentación consultada también describe valores predeterminados que dependen del entorno (por ejemplo, modo compartido en máquinas de desarrollo, modo dedicado en CI/contenedores y límites de paralelismo). Esto confirma que la experiencia de empaquetado puede variar notablemente según la RAM, CPU y entorno de ejecución.

**Implicaciones propuestas:**

- `jweb package` debe mostrar que Native Image puede consumir recursos considerables antes de iniciar.
- Evaluar límites configurables de memoria y número de hilos.
- Probar perfiles de compilación conservador/rápido, si el coste de mantenerlos es razonable.
- No asumir que una máquina capaz de ejecutar `jweb dev` podrá compilar Native Image con una experiencia aceptable.
- Considerar CI como alternativa, pero no como sustituto obligatorio de la compilación local.
- Medir el compilador por separado del consumo normal de la CLI y de la aplicación final.

No se establece todavía una RAM mínima recomendada ni una configuración de paralelismo por defecto. Se determinará experimentalmente.

La CLI debería reutilizar instalaciones compatibles si el usuario lo permite. No duplicar automáticamente toolchains grandes.


## 7.9. Investigación comparativa: instaladores y gestores de toolchains — Fase 2 (Post-MVP)

**Propósito:** estudiar problemas documentados por proyectos existentes para convertirlos en requisitos preventivos del instalador del framework. Esta sección no afirma que todos los usuarios de esos proyectos sufran los problemas descritos ni utiliza incidencias individuales como estadísticas de frecuencia.

### 7.9.1. Flutter — dependencias acumulativas, detección del entorno y errores por falta de espacio

**Qué ofrece:** Flutter distribuye su propio SDK y utiliza `flutter doctor` para diagnosticar qué plataformas y herramientas están preparadas. Sus instrucciones actuales separan el SDK Flutter de toolchains por plataforma. Para Windows desktop exige Visual Studio (IDE distinto de VS Code) con el workload Desktop development with C++; el SDK Android, command-line tools, licencias y otros componentes son necesarios cuando se apunta a Android. En Linux, la documentación lista dependencias de paquetes que pueden llamarse distinto según distribución.

**Problemas documentados:**

- La guía oficial de troubleshooting incluye fallos por comando `flutter` no encontrado/PATH, conflictos entre varias versiones de Java, Android SDK command-line tools ausentes y licencias Android sin aceptar. Esto evidencia que detectar solo la presencia del SDK principal no basta: hay que diagnosticar cada target y las versiones cruzadas.
- Una incidencia de 2025 documenta que `flutter upgrade` parecía detenerse cuando el disco estaba casi lleno y el mensaje de error solo apareció después de interrumpir el proceso. Un colaborador explicó que el mecanismo de descarga con `curl` no ofrecía una forma directa de detenerse al quedarse sin espacio; establecer un timeout podía generar falsos positivos con conexiones lentas. La incidencia se cerró como no planificada. Es un caso concreto, no una afirmación de que todas las actualizaciones Flutter tengan ese defecto.
- Una incidencia histórica de 2021 describió crecimiento de `flutter/bin/cache/artifacts/flutter_runner_debug_symbols` hasta alrededor de 100 GB tras varias actualizaciones. Por su antigüedad y contexto no debe tratarse como tamaño actual del SDK ni como comportamiento normal; sí ilustra el riesgo de caches/versiones antiguas no retiradas.

**Lecciones para este proyecto:**

1. `doctor` debe distinguir requisitos por target y mostrar la causa exacta de cada advertencia.
2. Antes de descargar o actualizar, comprobar espacio disponible considerando descarga, extracción y coexistencia temporal de la versión anterior.
3. Mostrar progreso y errores de disco/red en cuanto se detecten; no dejar una operación aparentemente congelada.
4. Las actualizaciones deben tener rollback o conservar la versión anterior hasta validar la nueva.
5. La caché necesita inventario, límites configurables y limpieza explícita; no asumir que `upgrade` limpia todo lo antiguo.
6. Java instalado por el usuario, Java incluido por Android Studio y otros JDK deben detectarse como instalaciones diferentes; no cambiar `JAVA_HOME` silenciosamente.

**Aclaración sobre .NET:** la documentación oficial de Flutter consultada describe Visual Studio/C++ para Windows desktop, y paquetes del sistema para Linux desktop; no presenta .NET como requisito general del toolchain Linux de Flutter. La experiencia de .NET del usuario puede corresponder a otra herramienta o integración concreta y no se convierte en requisito general de Flutter sin evidencia adicional.

Fuentes: Flutter [instalación](https://docs.flutter.dev/install/with-vs-code), [setup Windows](https://docs.flutter.dev/platform-integration/windows/setup), [troubleshooting](https://docs.flutter.dev/install/troubleshoot), incidencia de [upgrade con disco lleno (2025)](https://github.com/flutter/flutter/issues/176497) e incidencia histórica de [crecimiento de caché (2021)](https://github.com/flutter/flutter/issues/76639).

### 7.9.2. Tauri — toolchain nativo y diferencias por distribución

**Qué ofrece:** una guía oficial de prerequisitos por sistema operativo y distribución. Tauri utiliza Rust, WebView2 en Windows, Xcode Command Line Tools en macOS y dependencias de WebKitGTK/GTK y build tools en Linux.

**Costes de instalación documentados:**

- En Windows se requieren Microsoft C++ Build Tools (workload Desktop development with C++) y WebView2 Runtime. Para generar MSI, la guía actual también documenta el requisito de la característica opcional VBScript; advierte que puede estar deshabilitada y que se encuentra en proceso de deprecación.
- En Linux, la guía proporciona comandos separados para Debian, Arch, Fedora y otras distribuciones porque nombres y paquetes cambian entre gestores y versiones.
- En macOS, para desktop se pueden utilizar Xcode Command Line Tools sin instalar el IDE Xcode completo; los targets móviles amplían los requisitos.
- La instalación Rust suele realizarse por separado mediante rustup.

**Lecciones para este proyecto:**

1. No describir la instalación como universal cuando depende de paquetes del host.
2. Separar `dev` de `package`: las herramientas de compilación nativa no deberían bloquear la instalación de la CLI ni el diagnóstico básico.
3. Detectar WebView y toolchain antes de iniciar build.
4. No asumir que instalar un navegador implica que el runtime WebView requerido esté instalado.
5. Tratar formatos de instalador (por ejemplo MSI) como targets con prerequisitos propios, no como una simple opción de extensión de archivo.

Fuente: [Tauri prerequisites](https://tauri.app/start/prerequisites/).

### 7.9.3. Wails v3 — simplificación de setup, pero matriz de WebKit por versión de distribución

**Qué ofrece:** `wails3 doctor` para diagnosticar el host y un wizard `wails3 setup` descrito como experimental en la guía consultada. La instalación rápida presupone que Go está instalado; Wails v3 requiere Go 1.26 o superior según su documentación actual.

**Costes y fricciones documentados:**

- Linux requiere GCC, pkg-config, GTK4 y WebKitGTK 6.0 para la ruta predeterminada.
- La documentación indica que Ubuntu 24.04+ y Debian 13+ cumplen la ruta GTK4 predeterminada. Sistemas como Ubuntu 22.04 y Debian 12, que distribuyen WebKit2GTK 4.1, necesitan una ruta legacy GTK3 opt-in.
- El roadmap de Wails v3 indica que el soporte legacy GTK3 se mantiene solo en v3.0.x y se elimina en v3.1.
- Windows requiere WebView2 Runtime (normalmente presente en Windows 10/11); macOS requiere Xcode Command Line Tools.

**Lecciones para este proyecto:**

1. `doctor` resulta más importante que un instalador que intenta adivinar y modificar el sistema.
2. La versión de WebKitGTK de la distribución puede determinar la compatibilidad; se necesita una matriz de distribuciones/versiones probadas.
3. Los adaptadores nativos y sus versiones mínimas deben estar desacoplados del CLI.
4. La compatibilidad legacy debe tener política explícita de mantenimiento y retirada.
5. No prometer una instalación en cinco minutos sin aclarar qué toolchain se presupone ya instalado.

Fuentes: [Wails v3 installation](https://wails.io/quick-start/installation/), [compatibility/FAQ](https://wails.io/faq/) y [roadmap](https://wails.io/status/).

### 7.9.4. rustup — perfiles, alias de toolchains, espacio y red

**Qué ofrece:** rustup es un gestor dedicado de toolchains. Permite perfiles `minimal`, `default` y `complete`; su documentación recomienda `minimal` para instalaciones reducidas/CI y advierte explícitamente que `complete` no debería utilizarse como configuración normal. Los componentes adicionales pueden instalarse a demanda.

**Problemas documentados:**

- Una incidencia de seguimiento abierta en 2025/2026 identifica descargas redundantes cuando distintas referencias como `stable`, `1.92` y `1.92.0` representan esencialmente la misma toolchain. En comentarios se señala el coste en ancho de banda, tiempo y espacio.
- Otra propuesta de rustup pide mejor garbage collection/identificación de toolchains no usadas para ayudar a recuperar espacio; es una petición de mejora, no prueba de que todas las instalaciones acumulen necesariamente toolchains.
- Incidencias anteriores muestran fallos con proxies corporativos, autenticación de proxy y validación de certificados. Estos casos recuerdan que un instalador de toolchains debe diseñarse para redes restringidas, no solo para conexiones directas.

**Lecciones para este proyecto:**

1. Definir perfiles pequeños y aditivos: CLI-only, development y native-package; no descargar componentes opcionales por defecto.
2. Canonicalizar una toolchain por versión real + distribución + OS + arquitectura + componentes, no solo por alias o nombre del proyecto.
3. Reutilizar artefactos idénticos entre proyectos y perfiles.
4. Separar inventario de toolchains de la caché de descargas; ofrecer `list`, `cache inspect` y limpieza segura más adelante.
5. Considerar proxy HTTP(S), certificados corporativos, mirrors y reintentos como requisitos del gestor, sin desactivar TLS para “arreglar” errores.

Fuentes: [rustup profiles](https://rust-lang.github.io/rustup/concepts/profiles.html), [tracking issue: deduplicate toolchains](https://github.com/rust-lang/rustup/issues/4663), [toolchain garbage collection proposal](https://github.com/rust-lang/rustup/issues/4548) e [incidencia de proxy](https://github.com/rust-lang/rustup/issues/1712).

### 7.9.5. nvm — shell integration y PATH

**Qué ofrece:** nvm instala Node por usuario y permite seleccionar versiones, pero la interfaz `nvm` se carga como función de shell. Su documentación requiere añadir una inicialización a archivos como `.bashrc`, `.bash_profile`, `.profile` o `.zshrc` según el shell.

**Problemas documentados:** su propia guía de troubleshooting explica que `nvm: command not found` puede ocurrir si el archivo correcto del shell no carga la inicialización, o hasta que se reinicie/recargue la terminal. También aclara que `which nvm` no funciona porque `nvm` es una función, no un ejecutable. La desinstalación manual requiere quitar las líneas agregadas a los archivos de configuración.

**Lecciones para este proyecto:**

1. La CLI debe ser un ejecutable real y funcionar desde Bash, Zsh, Fish, PowerShell y CMD sin ser una función de shell.
2. No depender de modificaciones de archivos de inicialización para operar.
3. Si alguna integración de shell se ofrece después, debe ser opcional, reversible y con backup.
4. Instalación, actualización y desinstalación no deben requerir que el usuario conozca qué dotfile utiliza.

Fuente: [nvm README — troubleshooting e instalación](https://github.com/nvm-sh/nvm#troubleshooting-on-linux).

### 7.9.6. Volta — riesgo de modificar PATH en Windows

Un issue de Volta abierto en 2024 describe un instalador que utilizaba `setx` para escribir `PATH` y el autor reportó que el límite de longitud de `setx` podía truncar una variable PATH larga. En comentarios posteriores otros usuarios informaron daños similares. Este issue es un reporte de bug específico; no debe interpretarse como una tasa general de fallos de Volta.

**Lección para este proyecto:** no reconstruir ni reemplazar el PATH completo. Si se ofrece modificarlo:

- hacerlo solo con consentimiento explícito;
- usar una API apropiada para modificar la entrada del usuario en el registro de Windows;
- preservar todos los segmentos existentes;
- comprobar el resultado y conservar una copia recuperable;
- ofrecer una instalación sin modificación del PATH y documentar cómo invocar la CLI por ruta.

Fuente: [Volta issue #1933 — Installation breaks PATH on Windows](https://github.com/volta-cli/volta/issues/1933).

### 7.9.7. Nix — reproducibilidad a cambio de mayor peso de instalación del gestor

Nix ofrece builds aislados, compartición entre usuarios y entornos reproducibles. Sin embargo, la página oficial recomienda la instalación multi-user en Linux con systemd, SELinux deshabilitado y sudo disponible. La misma página reconoce que requiere root para el daemon, crea usuarios de build y una unidad systemd, y es más difícil de desinstalar. La instalación single-user también puede necesitar sudo para crear `/nix`.

**Lecciones para este proyecto:**

1. Ofrecer integración con Nix/flake no debe implicar instalar Nix automáticamente.
2. No añadir Nix como dependencia obligatoria del framework.
3. El entorno declarativo será un camino opcional para quien ya use Nix.
4. No presentar un gestor de entornos completo como una instalación “ligera” si su coste supera lo que el proyecto requiere.

Fuente: [Nix installation](https://nixos.org/download/).

### 7.9.8. Go toolchain management — patrón positivo de referencia

Desde Go 1.21, el comando `go` puede seleccionar y descargar automáticamente otra toolchain cuando el `go.mod` o `go.work` del proyecto declara una versión superior. La descarga se gestiona como módulo, usa la infraestructura de módulos y checksums, y la toolchain descargada no necesita añadirse al PATH ni reemplazar la instalación base.

**Lección para este proyecto:** estudiar un modelo similar para JDK/GraalVM y Node: selección declarativa por proyecto, descarga verificada bajo demanda, caché compartida y ejecución de la versión resuelta sin modificar instalaciones globales ni PATH. No copiar necesariamente la implementación Go; reutilizar el patrón de UX.

Fuente: [Go Toolchains](https://go.dev/doc/toolchain).

### 7.9.9. Síntesis comparativa

| Proyecto | Fricción o problema documentado | Principio que se adopta como aprendizaje |
|---|---|---|
| Flutter | Dependencias por target; JDK/SDK/licencias; PATH; errores de disco poco visibles; casos de cache growth. | Diagnóstico por target, preflight de espacio, logs/progreso, cache GC y rollback. |
| Tauri | Rust + compilador nativo + WebView; paquetes Linux por distro; detalle extra para MSI. | Diferenciar dev/package y compatibilidad por OS/formato. |
| Wails | Go requerido; GTK/WebKit versionado por distro; camino legacy con retirada anunciada. | `doctor`, matriz de compatibilidad y política de soporte explícita. |
| rustup | Perfiles, descargas duplicadas por alias, limpieza de toolchains y proxies. | Perfiles mínimos, canonicalización, caché deduplicada, GC y soporte proxy. |
| nvm | Inicialización dependiente de shell y command-not-found. | CLI ejecutable independiente de dotfiles. |
| Volta | Reporte de truncamiento PATH por `setx`. | Nunca reemplazar PATH de forma destructiva; opt-in y rollback. |
| Nix | Multi-user requiere root/daemon/systemd y es más complejo de desinstalar. | Nix opcional; no instalar gestor adicional por defecto. |
| Go | Toolchain por módulo descargada/verificada sin modificar PATH. | Herramientas por proyecto y auto-resolución verificable. |

**Nota metodológica:** los issues son casos concretos o propuestas de mejora. Se citan para extraer riesgos que el diseño puede prevenir; no permiten cuantificar cuán frecuentes son esos fallos ni concluir que el proyecto de referencia sea globalmente deficiente.

## 7.10. Requisitos de instalador derivados de la investigación — propuestas por validar — Fase 2 (Post-MVP)

Los siguientes puntos se derivan de los casos anteriores. Son candidatos a requisitos, no decisiones de implementación cerradas.

### 7.10.1. Descargas y preflight de espacio

- Antes de descargar, mostrar tamaño comprimido estimado, espacio libre, espacio temporal estimado y tamaño instalado esperado, siempre que el manifiesto de release aporte esos datos.
- Calcular el peor caso temporal en el que coexisten el archivo descargado, su extracción, la toolchain previa y la nueva.
- Rechazar o pedir confirmación si no hay espacio suficiente; nunca continuar silenciosamente hasta agotar el disco.
- Descargar a un directorio temporal; verificar checksum y firma antes de activar.
- Activar mediante rename/swap atómico cuando el sistema lo permita; conservar la versión anterior hasta verificar la nueva.
- Limpiar residuos de instalaciones interrumpidas sin borrar cachés válidas.
- Mostrar progreso de bytes, fase actual y errores de red/disco de forma inmediata.
- Reintentar errores transitorios con límites; permitir reanudar o repetir de forma segura cuando la fuente lo permita.

### 7.10.2. Caché y deduplicación

- La identidad de un artefacto debe considerar herramienta, versión exacta, plataforma, arquitectura, variante/distribución y componentes.
- Los alias de versión deben resolverse a una identidad canónica antes de descargar.
- Dos proyectos que requieran exactamente el mismo artefacto deberían reutilizar una sola copia de caché.
- Las dependencias adicionales deben ser componentes explícitos y no provocar reinstalar toda la toolchain.
- Un lockfile/manifiesto del proyecto debería registrar versiones exactas para reproducibilidad.
- La limpieza debe diferenciar descargas temporales, caché reutilizable y toolchains activas.
- No borrar automáticamente herramientas usadas por un proyecto; cualquier GC debe consultar referencias/locks y pedir confirmación cuando exista riesgo.

### 7.10.3. Perfiles mínimos

Investigar una instalación por capacidades, inspirada en perfiles de rustup:

- `cli-only`: binario CLI y metadatos mínimos.
- `development`: solo JDK compatible y frontend tooling realmente usado por el proyecto.
- `native-package`: GraalVM Native Image y validación del compilador nativo del host.

No instalar documentación, IDEs, Android toolchains ni componentes de plataformas no seleccionadas.

### 7.10.4. Shell y variables de entorno

- La CLI será un ejecutable independiente, no una función que dependa de ser `source`-ada.
- Instalación sin editar dotfiles por defecto.
- No reemplazar PATH; si el usuario autoriza añadir una ruta, preservar el valor previo y verificar el resultado.
- No cambiar `JAVA_HOME`, `GRAALVM_HOME`, `NODE_HOME` ni otras variables globales sin consentimiento.
- Siempre permitir invocar la CLI por ruta absoluta aunque no se modifique PATH.

### 7.10.5. Red, proxies y seguridad

- Respetar configuración estándar de proxy HTTP(S) y el almacén de certificados del sistema cuando la implementación lo soporte.
- Dar mensajes claros ante errores de proxy, autenticación, DNS, TLS o checksum.
- No sugerir desactivar la validación TLS como solución genérica.
- Permitir configurar mirrors oficiales o corporativos mediante configuración explícita.
- Publicar hashes y firmas; verificar antes de ejecutar/activar artefactos.
- Considerar una modalidad offline si las toolchains requeridas ya están en caché o si el usuario aporta las rutas.

### 7.10.6. Diagnóstico y recuperación

- `doctor` debe ser no destructivo y dividir resultados por host, desarrollo y empaquetado.
- `doctor` debe decir qué comprobó, qué encontró, qué falta, por qué hace falta y qué operación requiere la dependencia.
- `setup` debe presentar el plan y el tamaño antes de descargar.
- Descargas/actualizaciones deben dejar estado recuperable ante Ctrl+C, pérdida de red, falta de espacio o fallo de verificación.
- Errores deben terminar con código de salida no cero y un diagnóstico accionable; no esconder mensajes hasta que el proceso sea interrumpido.
- Debe existir una forma de inspeccionar y limpiar artefactos parciales sin afectar toolchains válidas.

### 7.10.7. Lo que no se implementará solo por imitación

- No hacer un instalador universal que ejecute `apt`, `dnf`, `pacman`, `zypper` o Nix automáticamente sin consentimiento.
- No instalar Nix para que el framework funcione.
- No introducir un shell hook permanente como condición de uso.
- No descargar toolchains completas o todos los targets por defecto.
- No implementar auto-GC agresivo en el MVP.
- No prometer soporte proxy/offline hasta probarlo con escenarios reales.

### 7.10.8. Pendientes de investigación/decisión

1. Qué mecanismo usará el bootstrapper para autenticar el manifiesto inicial y el binario (firma de release, claves embebidas, rotación de claves y hashes).
2. Qué formato tendrá el inventario de toolchains y referencias por proyecto.
3. Qué mecanismo de lock impide que dos procesos descarguen/actualicen la misma toolchain simultáneamente.
4. Cómo se reanudan descargas y cómo se limpia una extracción parcial.
5. Cómo estimar el espacio requerido sin asumir que tamaño comprimido equivale a tamaño extraído.
6. Si los toolchains se almacenan por versión completa o por artefactos de contenido deduplicados.
7. Qué controles de GC serán seguros para un MVP sin analizar todo el sistema de archivos.
8. Qué plataformas/shells/proxies entran en pruebas oficiales.
9. Qué errores de falta de espacio, PATH y proxy deben tener tests automatizados.
10. Si el instalador Bash será POSIX shell o Bash explícito; evitar depender de utilidades GNU no disponibles de forma idéntica en todos los sistemas.


## 7.11. Línea base de almacenamiento y descargas — investigación del 22-12-2026 — Fase 2 (Post-MVP)

**Propósito:** dejar de tratar el peso de las toolchains como una incógnita abstracta y utilizar artefactos reales publicados por sus proveedores. Los valores siguientes son una fotografía de versiones concretas, no límites de aceptación ni versiones que el framework ya haya elegido.

### 7.11.1. Cómo leer los tamaños

Distinguir siempre:

- **Descarga comprimida:** bytes transferidos desde el proveedor.
- **Espacio extraído/instalado:** bytes ocupados después de descomprimir o instalar. No debe inferirse a partir del archivo comprimido.
- **Espacio temporal máximo:** coexistencia del archivo descargado, extracción en staging, versión anterior y archivos temporales.
- **Cachés de dependencias:** paquetes del proyecto descargados por npm/pnpm, Maven o Gradle. No son equivalentes al tamaño de la herramienta.
- **Caché de artefactos:** archivos comprimidos que el gestor de toolchains decide conservar después de instalarlos.

Los sitios consultados redondean algunas cifras a MB/M; los valores se conservan como aproximaciones publicadas. No convertir estas cifras en presupuestos definitivos sin medir el espacio instalado en sistemas limpios.

### 7.11.2. Artefactos de referencia observados

| Componente | Versión/artefacto consultado | Plataforma | Descarga publicada | Observación |
|---|---|---|---:|---|
| GraalVM Community | 25 Innovation 6 / Graal 25.6.5.1 / JDK 25.0.5.1 | Linux x64 | 302 MB | Incluye JDK GraalVM y Native Image. Release 24-11-2026. |
| GraalVM Community | Mismo release | Linux AArch64 | 293 MB | Artefacto distinto por arquitectura. |
| GraalVM Community | Mismo release | macOS AArch64 | 309 MB | Artefacto distinto por plataforma. |
| GraalVM Community | Mismo release | Windows x64 | 302 MB | ZIP. |
| Eclipse Temurin JDK | 25.0.5.1+2 | Linux x64 | 141 MB | JDK normal; no sustituye la distribución GraalVM con Native Image. |
| Oracle JDK | 25.0.5.1 | Linux x64 | 207.05 MB | Archivo comprimido x64; sirve para comparar proveedores, no para Native Image. |
| Node.js | 24.24.0 | Linux x64 | 32 MB | TAR.XZ; npm aparece incluido en la información de la release. |
| Node.js | 24.24.0 | Windows x64 | 38 MB | ZIP. |
| Node.js | 24.24.0 | macOS x64 | 29 MB | TAR.XZ, según el índice de distribución. |
| Apache Maven | 3.10.3 `bin.zip` | Multiplataforma | 9 MB (9,439,663 bytes) | El reporte del proyecto Apache da el tamaño exacto del ZIP. El TAR.GZ aparece en torno a 8.9 MiB en el índice de artefactos. |
| Gradle | 9.9.4 `bin.zip` | Multiplataforma | 128.81 MB | Distribución binaria recomendada para la ejecución habitual. |
| Gradle | 9.9.4 `all.zip` | Multiplataforma | 229.22 MB | Paquete más completo; no usarlo por defecto. |
| WebKitGTK | `libwebkitgtk-6.0-4` de Ubuntu 24.04 Noble, amd64 | Linux Ubuntu 24.04 | 24.72 MB descarga / 92.344 MB instalado | Solo este paquete. No incluye el coste agregado de todas sus dependencias. |

**Fuentes principales:** [GraalVM Community release assets 25i6](https://github.com/graalvm/graalvm-ce-builds/releases/expanded_assets/graal-25.6.5.1), [Temurin releases](https://adoptium.net/temurin/releases), [Oracle JDK downloads](https://www.oracle.com/java/technologies/downloads/), [Node.js 24.24.0 distribution index](https://nodejs.org/download/release/v24.24.0/), [Apache Maven 3.10.3 release report](https://releases.apache.org/report/maven/3.10.3/binaries/apache-maven-3.10.3-bin.zip), [Gradle distributions](https://services.gradle.org/distributions/) y [Ubuntu package metadata for WebKitGTK](https://packages.ubuntu.com/noble/amd64/libs/libwebkitgtk-6.0-4).

**Precauciones de interpretación:**

- El artefacto de GraalVM medido corresponde al canal Community 25 Innovation 6, con JDK 25.0.5.1. La selección entre canal `25.0 LTS` e `Innovation` continúa pendiente. No convertir la cifra de 302 MB en una promesa para releases futuras.
- Temurin y Oracle JDK son referencias para un JDK normal. No contienen necesariamente la misma funcionalidad ni reemplazan el toolchain de Native Image.
- El tamaño descargado de WebKitGTK no representa el tamaño de la transacción APT completa; la dependencia y los paquetes ya presentes cambian el incremento real.
- No se han obtenido todavía tamaños extraídos consistentes para GraalVM, Temurin, Node, Maven y Gradle en un mismo sistema de archivos limpio.

### 7.11.3. Subtotales ilustrativos de descargas

Los siguientes totales son sumas aritméticas de los artefactos de referencia anteriores. No representan el tamaño total de un entorno real ni incluyen dependencias del proyecto, dependencias del sistema, CLI, extracción o espacio temporal.

| Escenario de referencia Linux x64 | Cálculo | Subtotal de descarga aproximado |
|---|---|---:|
| Desarrollo gestionado con Temurin + Node + Maven | 141 + 32 + 9 | 182 MB |
| Desarrollo gestionado con Temurin + Node + Gradle BIN | 141 + 32 + 128.81 | 301.81 MB |
| Perfil con capacidad Native Image: GraalVM + Node + Maven | 302 + 32 + 9 | 343 MB |
| Perfil con capacidad Native Image: GraalVM + Node + Gradle BIN | 302 + 32 + 128.81 | 462.81 MB |

Estos escenarios asumen que no hay instalaciones reutilizables. Si Node, JDK/GraalVM o el build tool ya están disponibles y son compatibles, el instalador no debe volver a descargarlos. Si el proyecto usa assets web ya compilados, Node puede no ser necesario.

El perfil Native Image debe contar GraalVM como JDK completo para evitar sumar automáticamente Temurin + GraalVM como dos JDK administrados por el framework. En caso de que el usuario ya tenga un JDK externo compatible para `dev`, puede reutilizarlo; GraalVM solo se añade cuando la compilación nativa se solicita. La política exacta de selección/reemplazo de proveedor permanece pendiente.

### 7.11.4. Implicaciones directas para el instalador

1. **CLI-only debe seguir siendo realmente CLI-only.** No descargar JDK, GraalVM, Node, Maven o Gradle al instalar la CLI.
2. **GraalVM es el componente dominante del perfil Native Image.** El artefacto Linux x64 de referencia es 302 MB comprimidos, antes de extraerlo. Esto justifica que `jweb dev` no exija instalar Native Image si puede funcionar con un JDK existente.
3. **No instalar Maven y Gradle simultáneamente.** El proyecto debe elegir uno. Su wrapper descarga la distribución elegida cuando se ejecuta por primera vez y debe compartir la caché correspondiente entre proyectos.
4. **Para Gradle, utilizar `bin`, no `all`, por defecto.** En la referencia consultada se ahorran aproximadamente 100.41 MB de descarga frente a `all`.
5. **La elección de Maven o Gradle afecta el coste del primer build.** Maven 3.10.3 se sitúa alrededor de 9 MB; Gradle 9.9.4 BIN, alrededor de 128.81 MB. Proponer Maven como build tool predeterminado de la plantilla podría reducir el primer coste de descarga, pero no es una decisión aprobada y debe evaluarse también por DX y mantenimiento.
6. **No gestionar un JDK normal y GraalVM como dos descargas obligatorias.** Si se requiere Native Image y no existe un JDK compatible, evaluar usar GraalVM como único JDK administrado del proyecto, dado que GraalVM es un JDK completo. Si el desarrollador ya tiene un JDK adecuado, se puede reutilizar para desarrollo y descargar GraalVM solo para packaging.
7. **Las dependencias frontend no tienen tamaño fijo.** `node_modules`, el store de pnpm y las cachés npm dependen del lockfile y del template. Medir una plantilla de referencia con lockfile fijado; no sumarlos como una cifra universal.
8. **Las dependencias de Linux deben estimarse mediante el gestor del sistema.** El instalador debe consultar el tamaño real de la transacción del gestor de paquetes cuando pueda hacerlo, no limitarse al tamaño de `libwebkitgtk`.
9. **Publicar metadatos por artefacto.** El manifiesto de toolchains debería registrar URL/version/OS/arquitectura, SHA-256, bytes comprimidos y, cuando sea medible, bytes extraídos. Si el proveedor no publica `Content-Length` o tamaño fiable, la CLI debe indicarlo como estimación no disponible y no inventar el valor.
10. **Distinguir caché de instalación.** La CLI debe explicar si conserva el archivo descargado tras extraerlo. Conservarlo acelera reinstalaciones offline, pero aumenta el almacenamiento; borrarlo reduce espacio, pero obliga a descargarlo otra vez.

### 7.11.5. Modelo de estimación de espacio

La CLI debe mostrar por separado:

- `download_total`: suma de los artefactos que faltan y realmente se descargarán;
- `installed_delta`: espacio adicional esperado una vez extraídos/instalados los artefactos;
- `temporary_peak`: espacio libre máximo requerido mientras coexisten descargas, extracción en staging y temporales;
- `cache_retained`: espacio de archivos comprimidos que se conservarán después;
- `system_dependencies_delta`: incremento previsto por el gestor de paquetes del sistema, si puede obtenerse;
- `project_dependencies`: dependencias del frontend/backend del proyecto, calculadas desde el lockfile o medidas después de resolverlas.

Fórmula conceptual, pendiente de implementación y calibración:

```text
required_free_space ≈
    missing_downloads
  + staged_extraction
  + build_temporary_peak
  + other_temporary_files
  + safety_margin
```

El espacio de toolchains ya instaladas forma parte del uso actual del disco; no debe volver a sumarse como incremento, aunque debe considerarse al decidir si se conserva una versión antigua durante una actualización.

### 7.11.6. Próximas mediciones necesarias

Antes de fijar límites de almacenamiento, crear una máquina/VM limpia por plataforma y medir:

1. CLI sola: descarga, tamaño instalado, espacio temporal máximo y actualización.
2. Desarrollo con JDK existente + Node faltante.
3. Desarrollo con toolchains gestionadas, una vez con Maven y otra con Gradle BIN.
4. Native Image con GraalVM gestionado, sin descargar un segundo JDK normal.
5. Linux: transacción completa de dependencias WebKitGTK/GTK en Ubuntu y Fedora; posteriormente NixOS con derivación/closure de la devShell.
6. Tamaño extraído de cada toolchain y coste de conservar o eliminar el archivo comprimido.
7. Una plantilla React + Vite + TypeScript con lockfile fijado: descarga de dependencias, `node_modules`/store y cachés después del primer build.
8. Actualización de cada toolchain manteniendo la versión anterior hasta validar la nueva; registrar el pico de espacio.

**No se aprueban todavía límites numéricos.** Esta investigación proporciona una línea base, no un presupuesto final.

### 7.11.7. Decisiones que siguen abiertas

- Si la plantilla inicial tendrá Maven como opción predeterminada para reducir descargas, manteniendo Gradle como alternativa completa.
- Si el JDK administrado por defecto será Temurin para desarrollo, GraalVM para proyectos Native Image o una selección según perfil.
- Qué distribución/canal de GraalVM 25 se fijará: 25.0 LTS o 25 Innovation.
- Si el gestor conserva los archivos comprimidos después de extraerlos y durante cuánto tiempo.
- Cuánto margen de espacio libre se exige antes de descargas/actualizaciones; debe definirse tras medir picos reales.
- Cuánto espacio instalado ocupan los artefactos en cada OS/arquitectura.
- Cómo estimar automáticamente dependencias del proyecto y transacciones de paquetes del sistema.
- Qué tamaño/espacio de CLI-only, development y native-package se considerará aceptable.

---

## 7.12. Espacio instalado, espacio temporal y actualizaciones seguras — investigación del 22-12-2026 — Fase 2 (Post-MVP)

**Propósito:** definir cómo calcular y controlar el espacio ocupado después de instalar toolchains, durante actualizaciones y durante compilaciones. Esta sección amplía la línea base de descargas de 7.11. No establece todavía presupuestos numéricos ni límites de aceptación.

### 7.12.1. Cuatro magnitudes que no deben confundirse

1. **Descarga comprimida:** archivo recibido desde el proveedor.
2. **Huella persistente instalada:** directorio extraído de la toolchain, CLI, dependencias del proyecto, artefactos de build y cachés que se conservan.
3. **Pico temporal de instalación/actualización:** coexistencia de archivo descargado, extracción en staging, versión previa y archivos temporales.
4. **Pico temporal de compilación:** directorios temporales del builder, objetos/intermedios, clases/JAR, assets del frontend y ejecutable final.

El tamaño comprimido no permite inferir de manera fiable el espacio extraído. Los proveedores publican con más regularidad el tamaño del archivo que el tamaño descomprimido. Por ello, los tamaños instalados de GraalVM, Temurin, Node, Maven y Gradle siguen siendo una medición pendiente en entornos limpios y comparables.

### 7.12.2. Evidencia sobre cachés y almacenamiento de los gestores existentes

| Gestor | Comportamiento documentado | Implicación para el framework |
|---|---|---|
| npm | La caché se almacena en una ubicación configurable; su contenido está direccionado por contenido y se verifica. La caché puede crecer y npm no la elimina automáticamente de manera periódica. `npm cache verify` verifica el contenido y recoge entradas no necesarias. | JWeb no debe copiar ni administrar la caché de npm. Debe permitir consultar su ubicación y dejar su mantenimiento a npm. |
| pnpm | Utiliza un almacén global direccionado por contenido; los archivos de `node_modules` pueden usar hard links o reflinks hacia el almacén. `pnpm store prune` elimina paquetes no referenciados. | Es una buena referencia para deduplicación. El beneficio de hard links depende de que el almacén y el proyecto estén en el mismo sistema de archivos; medir el comportamiento real en cada plataforma. |
| Gradle | Mantiene distribuciones Wrapper, dependencias y metadatos en Gradle User Home. Gradle realiza limpieza periódica de cachés y distribuciones no utilizadas, con reglas de retención configurables. | No implementar un segundo GC para cachés Gradle. Usar Wrapper `bin` y respetar el ciclo de vida de Gradle. |
| Maven | Mantiene un repositorio local compartido, por defecto `${user.home}/.m2/repository`, configurable mediante `settings.xml`. | JWeb no debe eliminar ni duplicar este repositorio; la limpieza del repositorio Maven debe ser independiente. |

Fuentes: npm cache; pnpm motivation/store; Gradle directory layout y dependency cache; Maven local repository. Se añaden en la sección 14.

**Advertencias:**

- `node_modules` y cachés dependen del lockfile y del proyecto; no existe un tamaño universal para una plantilla React.
- pnpm puede deduplicar archivos entre proyectos, pero no debe asumirse que elimina todo consumo local: enlaces, metadatos y copias de fallback también ocupan espacio.
- Limpiar pnpm con demasiada frecuencia puede obligar a descargar otra vez paquetes que vuelvan a necesitarse al cambiar de rama.
- Gradle ya tiene limpieza propia; no se debe borrar manualmente su caché mientras haya builds o daemons utilizándola.
- Maven y Gradle pueden descargar dependencias/plugins adicionales en el primer build. Los artefactos de wrapper no equivalen al total del repositorio local.

### 7.12.3. Native Image: el build requiere medición separada

La documentación de GraalVM 25 explica que Native Image procesa bytecode, realiza análisis estático y compila un ejecutable específico para el sistema/arquitectura. El output del builder incluye estadísticas de recursos y artefactos generados.

Un ejemplo de salida documentado por GraalVM muestra 13.24 GB de recursos de memoria y 16 threads para una máquina concreta. **Esto no es un mínimo, una recomendación ni una cifra de espacio en disco**; únicamente demuestra que el builder puede aprovechar una cantidad considerable de memoria y paralelismo disponibles. No utilizar el ejemplo como requisito del framework.

La documentación también describe fases de compilación y creación del ejecutable. No publica un multiplicador universal de espacio temporal por tamaño del proyecto. Por tanto, el espacio temporal debe medirse para el prototipo real y para aplicaciones de distintos tamaños.

**Propuesta:** medir por build, al menos:

- espacio libre antes y después;
- tamaño máximo del directorio temporal del builder;
- tamaño de `target/` o `build/` y artefactos intermedios;
- tamaño del frontend compilado;
- tamaño del ejecutable nativo y símbolos/debug info, si se generan;
- pico de RAM, CPU y número de threads;
- duración del build;
- resultado tras build exitoso, fallido o cancelado.

No configurar opciones de diagnóstico que conserven temporales en builds normales sin comprobar expresamente su comportamiento en la versión de GraalVM fijada. Las opciones que mantienen temporales para inspección pueden dejar ocupación adicional y deben ser explícitas.

Fuente principal: GraalVM 25 Native Image Build Overview y Build Output; se incluyen en la sección 14.

### 7.12.4. Modelo del pico de espacio durante instalación y actualización

La instalación propuesta debe descargar y verificar el archivo antes de extraerlo en un directorio de staging. No debe sobrescribir una toolchain activa directamente.

Definiciones:

- `A`: tamaño del archivo comprimido que aún debe descargarse.
- `E`: tamaño de la nueva toolchain una vez extraída.
- `T`: temporales propios de la extracción/verificación.
- `B`: temporales de compilación, si la operación también construye algo.
- `P`: espacio adicional requerido por la transacción del gestor de paquetes del sistema.
- `M`: margen de seguridad que todavía debe definirse mediante mediciones.
- `O`: otras versiones que se conservan para rollback o porque algún proyecto las tiene fijadas.

Modelo conceptual para una instalación limpia:

```text
peak_extra_install ≈ A + E + T + M
```

Si el archivo ya existe en caché y está verificado, `A` puede ser cero para la nueva descarga; el archivo cacheado sigue ocupando espacio persistente.

Modelo conceptual para una actualización conservando la versión anterior:

```text
peak_extra_update ≈ A + E + T + M
```

La versión anterior `O` ya ocupa espacio antes de iniciar la actualización; no debe contabilizarse como espacio libre que se necesita de nuevo. Sin embargo, sí forma parte del uso total después de instalar la versión nueva. Si se conserva el archivo comprimido, también permanecerá como incremento persistente.

Modelo conceptual de compilación nativa:

```text
peak_extra_native_build ≈ B + build_outputs + frontend_assets + M
```

Los modelos son una guía para el preflight, no una fórmula aprobada con valores universales. La extracción, el instalador del sistema y Native Image pueden generar temporales adicionales que deben medirse.

### 7.12.5. Actualización segura por versiones inmutables

**PROPUESTA DE DISEÑO:** evitar actualizar toolchains en el mismo directorio activo. Utilizar directorios versionados y una promoción final tras validación.

Flujo conceptual:

1. Resolver versión, OS, arquitectura y proveedor desde un manifiesto fijado por proyecto/framework.
2. Comprobar si la versión exacta ya está instalada y si su integridad es válida.
3. Calcular y mostrar el espacio que se puede estimar: descarga faltante, extracción esperada, caché retenida y espacio temporal medido/estimado.
4. Descargar a un archivo temporal `.part`; no tratarlo como instalación utilizable.
5. Verificar hash y, cuando exista, firma del proveedor. Un archivo incompleto o alterado nunca se extrae/promueve.
6. Extraer en `staging/` sobre el mismo sistema de archivos que el directorio final de toolchains, cuando se use promoción mediante rename.
7. Validar contenido y ejecutar comprobaciones mínimas de versión (`java -version`, `native-image --version`, `node --version`, según corresponda).
8. Promover la nueva versión mediante una operación de cambio final, conservando intacta la anterior.
9. Actualizar la referencia activa del usuario/proyecto solo después de la validación.
10. Eliminar staging y descargas parciales sobrantes; conservar la versión anterior mientras se necesite para rollback o esté referenciada por un proyecto.

En Linux/POSIX, `rename()` puede reemplazar atómicamente el nombre de destino cuando se cumplen las condiciones del sistema de archivos. Mantener staging y destino en el mismo sistema de archivos evita depender de una operación entre volúmenes que no tiene las mismas garantías. La implementación Windows/macOS deberá probar su propia operación de promoción y reemplazo; no extrapolar las garantías POSIX a todas las plataformas.

Windows MSIX es un precedente de actualización con side-by-side staging: Windows puede preparar una versión nueva sin modificar la que la aplicación utiliza actualmente. Es una referencia de diseño, no un requisito de usar MSIX para las toolchains.

**Requisitos propuestos derivados:**

- nunca borrar o alterar la versión activa antes de que la nueva esté validada;
- una descarga parcial no cuenta como toolchain instalada;
- una falta de espacio (`ENOSPC` o equivalente) debe dejar intacta la versión activa;
- limpiar staging/`.part` de una operación fallida sin borrar cachés ni toolchains válidas;
- bloqueo para evitar que dos procesos de JWeb instalen/promuevan la misma toolchain simultáneamente;
- detectar toolchains referenciadas por proyectos antes de permitir su eliminación;
- ofrecer rollback a una versión anterior cuando exista;
- comprobar espacio nuevamente entre fases críticas, porque el espacio libre puede cambiar después del preflight;
- no prometer que el preflight reserva espacio; es una estimación sujeta a concurrencia con otros procesos.

### 7.12.6. Política de caché propuesta

Separar explícitamente tres dominios:

1. **Caché JWeb:** descargas de toolchains, archivos temporales del instalador y metadatos de versiones administradas por JWeb.
2. **Cachés de gestores externos:** npm, pnpm, Maven y Gradle. JWeb las consulta o invoca mediante sus propias herramientas; no las elimina en `jweb clean`.
3. **Artefactos de proyecto:** `node_modules`, `target/`, `build/`, `dist/` y output nativo. Solo se eliminan mediante acciones explícitas de limpieza del proyecto.

Comandos candidatos para diseñar (no aprobados):

```text
jweb storage
jweb cache status
jweb cache prune --dry-run
jweb cache prune
jweb clean
```

Comportamiento deseado:

- `storage` muestra uso por categoría y distingue cachés, toolchains y outputs.
- `cache status` muestra tamaños de caché JWeb y ubicaciones de cachés externas conocidas sin modificar nada.
- `cache prune --dry-run` indica qué archivos JWeb se eliminarían y cuánto espacio se estima recuperar.
- `cache prune` solo elimina elementos gestionados por JWeb y no referenciados por proyectos.
- `clean` se limita a outputs temporales/de build del proyecto; nunca borra por defecto repositorios Maven, cachés Gradle, npm o pnpm.
- Las eliminaciones deben mostrar una estimación de espacio recuperable y requerir confirmación, salvo una limpieza automática de temporales parciales identificados de forma segura.

No programar GC global automático hasta tener referencias a versiones/proyectos y pruebas de concurrencia. La política de retención exacta queda pendiente.

### 7.12.7. Dependencias nativas del sistema

No intentar calcular a mano el tamaño completo de GTK/WebKitGTK, GCC, MSVC o Xcode por medio de una tabla fija mantenida por JWeb. Las dependencias y tamaños varían por distribución, versión, arquitectura y paquetes ya instalados.

**Propuesta:** utilizar el gestor nativo como fuente de la transacción:

- consultar el conjunto de paquetes que instalaría;
- presentar el tamaño de descarga e incremento de espacio instalado si el gestor lo informa;
- dejar que el usuario revise/autorice la operación;
- no duplicar una caché privada de paquetes del sistema;
- registrar los tamaños reales en pruebas de VM limpias para construir la matriz de compatibilidad.

La CLI no debe ejecutar `sudo`, `dnf`, `apt`, `pacman` o `nix` con privilegios ni confirmar una instalación sin consentimiento. Si no puede obtener un cálculo fiable, debe mostrarlo como desconocido y ofrecer el comando/documentación de la distribución detectada.

### 7.12.8. Riesgos y casos que deben probarse

| Escenario | Comportamiento esperado |
|---|---|
| Disco lleno durante la descarga | Mantener `.part` aislado; limpiar o permitir reanudar de forma segura; no exponer versión incompleta. |
| Disco lleno durante la extracción | Eliminar staging incompleto; versión activa permanece intacta. |
| Disco lleno durante Native Image | Reportar fase y path; conservar fuentes y dependencias; permitir limpieza de temporales controlada. |
| Interrupción de energía/proceso | Al reiniciar, detectar operaciones incompletas mediante manifiesto/lock y recuperar sin alterar toolchains válidas. |
| Actualización fallida | Mantener versión anterior activa y ofrecer diagnóstico. |
| Caché duplicada | Deduplicar por hash, versión, plataforma y arquitectura; no basarse únicamente en nombre de archivo. |
| Dos proyectos usan versiones distintas | Conservar ambas hasta que ninguna esté fijada ni en uso. |
| Dos procesos ejecutan setup simultáneamente | Bloqueo por artefacto/versión y promoción única. |
| Gestor externo limpia sus cachés | JWeb no debe asumir que los artefactos externos seguirán presentes. Los wrappers los pueden descargar de nuevo. |
| Cambio de rama con pnpm | No ejecutar `pnpm store prune` automáticamente; puede hacer falta volver a descargar paquetes. |
| Proyectos en sistemas de archivos diferentes | No asumir hard links entre el store global de pnpm y `node_modules`; medir fallback. |

### 7.12.9. Mediciones pendientes para cerrar el presupuesto

En VMs limpias por OS/arquitectura, medir al menos:

1. Tamaño extraído de GraalVM Community 25i6, Temurin 25, Node 24.24, Maven 3.10.3 y Gradle 9.9.4 BIN.
2. Instalación fresca: espacio libre antes, archivo descargado, staging máximo, instalación final y archivos cacheados.
3. Actualización: espacio previo, descarga, staging nuevo, versión antigua conservada, nuevo estado final y espacio tras GC.
4. Repetición de instalación con caché caliente: descargas evitadas y espacio incremental.
5. Interrupción por disco lleno en cada fase: recuperación, archivos residuales y estado activo.
6. Plantilla React+Vite con npm y pnpm: `node_modules`, store/cache, primer install y segundo proyecto con dependencias repetidas.
7. Proyecto Java equivalente con Maven y Gradle: wrapper, cachés y repositorio local después del primer y segundo build.
8. Native Image: espacio temporal máximo y output final en un proyecto pequeño, medio y con más dependencias.
9. Linux: simulación y transacción real de dependencias de WebKitGTK/GTK en Ubuntu y Fedora; NixOS por separado.
10. Actualización y limpieza con proyectos que fijan versiones antiguas.

Medir espacio a nivel de filesystem además de sumar tamaños de archivos (`du`/equivalente), porque hard links, reflinks, sparse files y metadatos pueden hacer que la suma lógica difiera del espacio realmente asignado.

### 7.12.10. Estado y decisiones abiertas

**Estado:** investigación y propuestas registradas; no hay umbrales ni política final aprobados.

Puntos que requieren medición/decisión:

- tamaños extraídos e instalados por OS/arquitectura;
- temporales reales de extracción y de Native Image;
- margen de espacio libre antes de instalar/actualizar;
- periodo de retención de toolchains antiguas y archivos comprimidos;
- si el instalador ofrece reanudación de descargas o reinicio desde cero;
- formato del manifiesto y bloqueo de instalaciones concurrentes;
- mecanismo de promoción atómica específico en Linux, Windows y macOS;
- política exacta de caché JWeb y comandos finales de storage/prune;
- integración con simulación de transacciones APT/DNF/Pacman;
- límites de uso de espacio por perfil `cli-only`, `development` y `native-package`.

No aprobar límites arbitrarios hasta completar la matriz de medición de 7.12.9.

## 7.13. Presupuesto de RAM y CPU del instalador, CLI y compilación — investigación del 22-12-2026 — Fase 2 (Post-MVP)

**Propósito:** definir qué procesos debe mantener ligeros el framework, qué recursos pertenecen a herramientas externas y qué controles debe exponer la CLI. Esta sección registra evidencia y propuestas; no fija todavía cifras mínimas ni máximas de RAM, CPU o tiempo.

### 7.13.1. Separación de responsabilidades y métricas

No atribuir todo el consumo de un comando a la CLI. Registrar, cuando sea posible, el proceso `jweb`, cada proceso hijo y el árbol completo de procesos.

Separar al menos estas capas:

1. **CLI propia:** `--version`, parseo de configuración, `doctor`, resolución de proyecto y salida de progreso.
2. **Instalación/toolchain manager:** descargas, verificación de hashes/firmas, extracción, actualización y limpieza.
3. **Herramientas frontend:** Node, npm/pnpm y bundler (por ejemplo Vite).
4. **Herramientas Java:** Maven/Gradle y sus procesos JVM.
5. **Native Image:** JVM del builder, compilador Graal, compilador C/C++ y linker.
6. **Aplicación desarrollada:** backend empaquetado y procesos auxiliares del WebView. Este punto pertenece también al benchmark del framework, no solo al presupuesto de CLI.

Métricas a registrar:

- memoria máxima del proceso (`Peak RSS`/working set) y memoria del árbol de procesos;
- en Linux, PSS del conjunto cuando sea posible, evitando sumar RSS de procesos que comparten páginas;
- memoria disponible antes de iniciar, memoria máxima durante la operación y memoria libre al terminar;
- tiempo de CPU consumido y tiempo de pared;
- paralelismo/hilos del builder y procesos concurrentes;
- fallos por OOM, throttling, swap, GC excesivo o terminación del sistema;
- comportamiento al cancelar con Ctrl+C y al quedarse sin recursos.

No comparar el RSS de `jweb` aislado con el RSS agregado de Tauri/Electron o de un árbol WebView; la unidad de comparación debe incluir todos los procesos que participan en la misma tarea.

### 7.13.2. Evidencia oficial: Native Image tiene consumo configurable, pero el límite de heap no es el RSS

La documentación de Oracle GraalVM JDK 25 explica que el constructor de Native Image se ejecuta sobre una JVM y que su análisis/compilación es computacionalmente intensivo.

Valores y comportamientos documentados:

- El límite de heap del builder puede configurarse mediante opciones JVM pasadas con `-J`, por ejemplo `-J-Xmx4g` o `-J-XX:MaxRAMPercentage=60.0`.
- El límite de heap no equivale al consumo total del proceso: RSS real puede ser mayor por memoria nativa, stacks y otras estructuras.
- En contenedores o CI con `$CI=true`, el comportamiento documentado usa un modo dedicado que puede tomar hasta 85 % de la memoria del sistema, con un máximo de 30 GiB.
- En estaciones de desarrollo intenta usar memoria disponible para reducir presión; si hay menos de 8 GiB disponibles, puede pasar al modo dedicado.
- De forma predeterminada puede utilizar todos los procesadores disponibles, con un máximo de 32 hilos.
- `--parallelism=N` permite reducir explícitamente el número de hilos y, por tanto, carga de CPU y memoria, a cambio de mayor duración.
- Las estadísticas del build incluyen `Peak RSS`, CPU load y GC; la documentación advierte que demasiada actividad de GC puede señalar presión de memoria.

**Implicación:** el framework no debe asumir que los valores por defecto son adecuados para cualquier equipo. `jweb package` debería ofrecer diagnóstico y controles explícitos para memoria y paralelismo. No fijar todavía sus valores por defecto.

Fuentes oficiales: [Oracle GraalVM JDK 25 — Native Image Build Output / Build Resources](https://docs.oracle.com/en/graalvm/jdk/25/docs/reference-manual/native-image/overview/BuildOutput/) y [GraalVM — Native Image Build Configuration / Memory Configuration](https://www.graalvm.org/reference-manual/native-image/overview/BuildConfiguration/).

### 7.13.3. Estadísticas de compilación: utilizar salida estructurada

Native Image dispone de `-H:BuildOutputJSONFile=<file.json>` para producir un archivo JSON de salida legible por herramientas. La documentación desaconseja que los programas analicen el texto humano de la terminal porque puede evolucionar entre versiones. El archivo JSON se produce solamente cuando el build termina correctamente.

La salida oficial incluye estadísticas como:

- límite de memoria y cantidad de hilos utilizados;
- etapas y duración del build;
- cantidad de tipos/métodos alcanzables;
- `Peak RSS`;
- CPU load;
- actividad del GC;
- artefactos producidos.

**Propuesta:** `jweb` debe solicitar y guardar el JSON de build cuando la versión de Native Image lo admita, asociándolo al identificador del build. Para builds fallidos, el JSON puede no existir; el framework debe conservar stdout/stderr y, si implementa monitorización externa, capturar por separado las estadísticas del proceso antes de su terminación.

No parsear el texto humano de Native Image para obtener métricas estructuradas. Fuentes: [Native Image Build Output — JSON](https://www.graalvm.org/jdk25/reference-manual/native-image/overview/BuildOutput/) y [Native Image Command-line Options](https://www.graalvm.org/jdk25.6/reference-manual/native-image/overview/Options/).

### 7.13.4. Opciones para reducir carga y su coste

Mecanismos ya disponibles:

| Necesidad | Mecanismo | Efecto / limitación |
|---|---|---|
| Limitar heap del builder | `-J-Xmx...` | Limita heap JVM; no es límite absoluto de RSS. |
| Limitar heap en porcentaje | `-J-XX:MaxRAMPercentage=...` | Ajusta límite según memoria reconocida por JVM; requiere margen para memoria fuera del heap. |
| Reducir hilos Native Image | `--parallelism=N` | Reduce carga y memoria de trabajo; puede aumentar duración. No es un porcentaje estricto de CPU del sistema. |
| Build rápido de desarrollo | `-Ob` | Reduce optimizaciones y acelera la compilación; puede reducir throughput máximo del ejecutable. No equivale a un límite de RAM/CPU. |
| Optimizar tamaño de binario | `-Os` | Prioriza tamaño; no debe asumirse que también reduce pico de RAM/CPU del builder. |

La documentación de GraalVM explica que `-Ob` reduce optimizaciones para acelerar builds, mientras que `-Os` está orientado al tamaño. Estas opciones no sustituyen los límites de heap y paralelismo.

Fuente: [GraalVM JDK 25 — Native Image Build Output / Quick Build Mode](https://www.graalvm.org/jdk25/reference-manual/native-image/overview/BuildOutput/).

### 7.13.5. Diseño propuesto para la CLI durante descargas y extracción

Las tareas de `setup` normalmente deberían ser operaciones de red y disco, no cargar archivos completos en memoria.

Principios propuestos:

- Descargar archivos en streaming hacia staging; no leer el artefacto completo en un `byte[]`/buffer de memoria.
- Calcular hashes mientras se reciben los bloques, sin releer el archivo completo si el algoritmo y la implementación permiten una verificación en streaming.
- Extraer entrada por entrada con buffers acotados; rechazar rutas absolutas, `..`, enlaces no permitidos y zip-slip antes de escribir.
- Limitar el número de descargas y extracciones simultáneas; evitar instalar varias toolchains grandes a la vez por defecto.
- No acumular ilimitadamente logs/stdout/stderr de los procesos hijos en RAM; emitir progreso y guardar logs acotados en disco.
- Propagar cancelación a procesos hijos y sus descendientes, limpiar staging incompleto y no tocar la versión activa.
- Evitar ejecutar frontend build, Maven/Gradle y Native Image simultáneamente en el perfil predeterminado hasta medir el pico combinado.
- En el MVP, considerar una secuencia predecible: resolver dependencias → compilar frontend → compilar backend → Native Image → empaquetar. El paralelismo entre fases quedará para después de medir que no perjudica equipos modestos.

Estas son decisiones de diseño candidatas; sus límites concretos de buffers, concurrencia y retención requieren implementación y pruebas.

### 7.13.6. Perfiles de recursos propuestos para Native Image

Se propone investigar tres perfiles conceptuales:

| Perfil | Propósito | Comportamiento candidato |
|---|---|---|
| `conservative` | Equipos con memoria/CPU limitadas o trabajo concurrente | Menor heap explícito y menos hilos; build más lento. |
| `balanced` | Uso general | Límite calculado a partir de memoria disponible y CPU efectiva, conservando margen para el SO y otras aplicaciones. |
| `performance` | Equipo dedicado a compilar | Más hilos y mayor presupuesto de memoria, con advertencia del consumo esperado. |

No aprobar todavía estos nombres ni valores. La CLI debe permitir que el usuario vea y sobrescriba la configuración efectiva antes de iniciar el build. Una futura interfaz podría aceptar valores explícitos de memoria y número de hilos, además de un modo automático.

**Precaución:** `--parallelism` controla los hilos usados por Native Image, pero no impone una cuota global estricta a todos los procesos del árbol. El compilador C/linker y otras fases pueden tener comportamiento propio. No anunciar `--parallelism` como un límite de CPU absoluto.

### 7.13.7. Diagnóstico de recursos (`doctor`)

`jweb doctor` debe informar, sin modificar el sistema:

- RAM física total y disponible, cuando el sistema operativo lo exponga;
- CPUs lógicas detectadas y límites efectivos de contenedor/cgroup cuando se puedan identificar;
- espacio libre en los volúmenes usados para caché, staging y build;
- toolchain seleccionada y su versión;
- requisitos detectados para la tarea solicitada (`dev` vs `package`);
- configuración de recursos que se aplicaría a Native Image;
- advertencias cuando el build pueda competir con otras aplicaciones por memoria o CPU.

La falta de una API uniforme entre Windows, Linux y macOS debe declararse. Si no puede detectarse una métrica o un límite de contenedor, `doctor` debe marcarlo como desconocido, no estimarlo como si fuera exacto.

### 7.13.8. Plan de medición

Crear una matriz por OS, arquitectura, RAM y número de CPUs. Empezar con Linux controlado y ampliar a Windows/macOS.

Medir por separado:

1. `jweb --version` en frío y caliente.
2. `jweb doctor` sin toolchains y con toolchains instaladas.
3. `jweb init` con caché vacía y caliente.
4. `jweb setup`: descarga, hash, extracción y verificación, separando fases.
5. `jweb dev`: CLI, servidor Vite, backend JVM y procesos WebView.
6. `jweb build`: Vite y Maven/Gradle; comparar ejecución secuencial y paralela.
7. `jweb package`: Native Image con distintos límites de heap y `--parallelism`.
8. Cancelación con Ctrl+C durante descarga, extracción y compilación.
9. Presión de recursos: poca memoria libre, CPU ocupada y límites de contenedor.
10. Repetición de builds para observar cachés y si el consumo cambia.

Registrar en cada prueba:

- RAM física total/disponible al iniciar;
- `Peak RSS` del builder y memoria agregada del árbol de procesos;
- PSS/medición equivalente cuando exista;
- CPU time, wall time, utilización promedio y número de workers;
- swap/throttling/OOM y errores;
- versión exacta de GraalVM, JDK, toolchain, OS, arquitectura y dependencias;
- resultado del build y estadísticas JSON oficiales cuando existan.

No utilizar solamente el uso de CPU instantáneo o el RSS del proceso principal. Hacer varias repeticiones y reportar mediana, máximos y dispersión. No convertir una prueba aislada en presupuesto general.

### 7.13.9. Evidencia ilustrativa que no debe convertirse en presupuesto

La página de documentación de GraalVM JDK 25 incluye un ejemplo de build `HelloWorld` con GraalVM CE 25-dev en Linux x86_64, GCC 12.2 y 16 procesadores: reporta un límite de memoria del builder de 13.24 GB, 16 hilos y `Peak RSS` de 1.93 GB. Es un ejemplo documental en una máquina concreta, no un benchmark del framework ni un mínimo oficial. Sirve para ilustrar que el límite de heap/build resources y el RSS observado son magnitudes diferentes.

Fuente: [GraalVM JDK 25 — ejemplo y estadísticas Native Image](https://www.graalvm.org/jdk25/reference-manual/native-image/overview/BuildOutput/).

### 7.13.10. Estado y decisiones abiertas

**Estado:** investigación registrada; no hay límites numéricos ni perfiles finales aprobados.

Pendientes:

- RAM mínima/recomendada para `dev` y `package`;
- límite inicial de memoria del builder y margen fuera del heap;
- número predeterminado de hilos de Native Image;
- si se ofrecerán perfiles `conservative`/`balanced`/`performance` y sus nombres definitivos;
- si las fases de build se ejecutan secuencialmente por defecto;
- métricas uniformes por OS y forma de medir árboles de procesos;
- detección de límites cgroup/container y límites equivalentes en Windows/macOS;
- tamaño de buffers y concurrencia de descargas/extracción;
- política de logs, cancelación y terminación de descendientes;
- umbrales de alerta/denegación por memoria o CPU insuficientes;
- pruebas con aplicaciones pequeñas, medianas y con dependencias Java representativas.

**No aprobar cifras de RAM, CPU, tiempos ni perfiles predeterminados hasta medir el prototipo real.** El framework debe exponer controles que ya ofrece Native Image y evitar asumir que un límite de heap es un límite total de memoria.


## 7.14. Fallos, cancelación e interrupciones del instalador — investigación del 22-12-2026 — Fase 2 (Post-MVP)

**Objetivo:** una descarga, instalación o actualización interrumpida no debe dejar una toolchain parcial como activa, destruir una versión que ya funciona ni impedir que el usuario vuelva a ejecutar la operación. La recuperación segura es obligatoria; la reanudación de descargas es una optimización condicionada a las capacidades del servidor.

Esta sección recoge propuestas de diseño derivadas de documentación de TUF, HTTP, sistemas de archivos, OWASP, Java y Windows. No constituye todavía una especificación aprobada ni una implementación.

### 7.14.1. Clases de interrupción

Separar los siguientes escenarios porque no todos permiten la misma limpieza:

1. **Cancelación controlada:** el usuario pulsa Ctrl+C, cancela la operación o cierra normalmente el proceso. La CLI puede cerrar streams, solicitar la terminación de los procesos hijos, guardar el estado y limpiar elementos temporales seguros.
2. **Fallo recuperable de operación:** error HTTP, DNS, proxy, permiso, checksum, extracción, falta de espacio o fallo de una herramienta externa. La CLI debe registrar la fase, no activar el artefacto y explicar el siguiente paso.
3. **Terminación forzada del proceso:** SIGKILL, TerminateProcess, cierre forzado del terminal o caída de la CLI. No se puede depender de un hook de limpieza. La próxima ejecución debe detectar la operación inconclusa.
4. **Fallo del sistema o energía:** reinicio, kernel panic o corte eléctrico. Puede haber escrituras no persistidas, por lo que el estado debe validarse de nuevo y no confiar solo en el último mensaje de progreso.

**Garantía objetivo:** en todos los casos, la versión activa anterior permanece intacta hasta que una versión nueva esté completa, verificada y validada. No prometer que los temporales siempre se eliminan inmediatamente tras SIGKILL o pérdida de energía; sí que puedan identificarse y recuperarse en una ejecución posterior.

La especificación TUF 1.0.37 expresa un principio útil: si una etapa de actualización falla, el cliente debe poder volver a intentarla y los errores no deben dejarlo en un estado irrecuperable. TUF también aborda ataques de rollback, freeze, mezcla de metadatos y entrega de artefactos incorrectos. Referencia: [TUF Specification 1.0.37 — workflow and security goals](https://theupdateframework.github.io/specification/latest/).

### 7.14.2. Máquina de estados propuesta

Toda operación mutadora de toolchain debe tener un identificador y un estado persistido. Estados candidatos:

```text
CREATED
  -> PREFLIGHTED
  -> DOWNLOADING
  -> DOWNLOADED
  -> VERIFIED
  -> EXTRACTING
  -> VALIDATED
  -> PROMOTING
  -> COMMITTED
  -> CLEANUP_PENDING
  -> COMPLETE
```

Estados terminales alternativos: `CANCELLED`, `FAILED`, `NEEDS_RECOVERY`. Un estado no se considerará terminal si existen recursos temporales sin clasificar.

El journal de la operación contendría, como mínimo:

- versión del esquema del journal;
- ID único de operación;
- tipo de operación (install/update/remove/self-update, cuando aplique);
- identificador lógico y versión de la toolchain;
- SO y arquitectura objetivo;
- URL/fuente del artefacto, tamaño esperado y hash esperado;
- ETag fuerte u otro validador, si existe;
- rutas gestionadas de `.part`, staging y destino;
- estado/fase y hora de última actualización;
- versión activa anterior y versión objetivo;
- resultado de las validaciones;
- error estructurado y código de salida, si falló.

No guardar tokens, contraseñas ni credenciales de proxy en el journal. La escritura del journal debe hacerse mediante archivo temporal y reemplazo seguro; el journal no puede convertirse en una segunda fuente ambigua frente al manifiesto de toolchains. Evaluar un formato JSON versionado para el MVP; SQLite solo si la concurrencia o la consistencia multioperación demuestra que un journal por operación no basta.

### 7.14.3. Descarga parcial y reanudación segura

**Propuesta:** descargar por streaming a un archivo aislado, por ejemplo `artifact.part`, con un sidecar de metadatos. No escribir nunca directamente sobre una toolchain instalada.

El sidecar guardará identificador de artefacto, versión, URL, tamaño esperado, hash esperado, bytes recibidos y validador HTTP (preferentemente ETag fuerte). Al reanudar:

1. comprobar que el `.part` y su sidecar pertenecen a la misma operación y artefacto;
2. comprobar el tamaño local real, no confiar ciegamente en el contador del sidecar;
3. solicitar el resto mediante `Range` y `If-Range` cuando el servidor admita rangos y exista un validador fuerte;
4. aceptar la continuación solo si la respuesta es `206 Partial Content` y `Content-Range` empieza exactamente en el byte esperado y corresponde a la representación esperada;
5. si el servidor responde `200`, el validador cambió, el rango no coincide o no se puede verificar la continuidad, descartar/reiniciar el parcial en lugar de concatenarlo;
6. al completar, comprobar longitud y hash completo; solo después marcar `DOWNLOADED`/`VERIFIED`.

HTTP Range es opcional. `If-Range` permite que el servidor ignore Range y entregue una representación completa cuando el validador no coincide; el cliente no debe anexar esa respuesta a los bytes antiguos. Referencias: [RFC 9110 §13.1.5 If-Range](https://www.rfc-editor.org/rfc/rfc9110.html#section-13.1.5), [RFC 9110 §14 Range Requests](https://www.rfc-editor.org/rfc/rfc9110.html#section-14), [Everything curl — resuming downloads](https://everything.curl.dev/usingcurl/downloads/resume.html).

No hacer reanudación obligatoria para el MVP. Si el servidor no admite rangos o no ofrece un validador seguro, la CLI reinicia la descarga. No desactivar TLS ante fallos. Aplicar límites de tamaño/tiempo y errores explícitos para evitar descargas indefinidas o agotamiento de disco.

### 7.14.4. Extracción aislada y segura

- Extraer únicamente después de validar el artefacto descargado.
- Crear un staging exclusivo por operación, con permisos restringidos al usuario.
- Mantener staging y destino final de toolchains en el mismo sistema de archivos cuando la promoción dependa de rename.
- Normalizar y validar cada ruta; rechazar rutas absolutas, `..`, rutas con unidad/UNC o cualquier entrada cuyo destino resuelto escape del staging.
- Controlar enlaces simbólicos y duros. Permitir solo enlaces necesarios y cuyo destino permanezca dentro del árbol extraído; no seguir enlaces creados por el propio archivo para escribir otras entradas.
- Limitar número de entradas, longitud de rutas y bytes extraídos según metadatos confiables o límites explícitos para reducir el riesgo de archivos comprimidos maliciosos o bombas de extracción.
- Validar permisos, archivos esperados y ejecutables antes de marcar la versión como preparada.
- No ejecutar binarios desde staging antes de validar procedencia, integridad y estructura.

OWASP describe Zip Slip mediante entradas como `../../...` y advierte que enlaces simbólicos/duros pueden permitir escritura fuera del destino. Recomienda validar cada entrada y controlar esos enlaces: [OWASP Path Traversal Prevention — Archive Extraction](https://cheatsheetseries.owasp.org/cheatsheets/Path_Traversal_Prevention_Cheat_Sheet.html#archive-extraction).

### 7.14.5. Promoción, commit y rollback

Mantener toolchains inmutables y versionadas; no extraer ni actualizar encima de la versión activa.

Flujo candidato:

1. Descargar, verificar, extraer y validar en staging.
2. Escribir el manifiesto local de instalación con versión, plataforma, origen, hash, archivos esperados y fecha.
3. Promover staging a una carpeta final de versión, con nombre único por herramienta/versión/plataforma/arquitectura y, si procede, hash del artefacto.
4. Actualizar la referencia activa del usuario/proyecto como una operación separada y pequeña, escribiendo primero un archivo temporal y reemplazando después el manifiesto/puntero activo.
5. Solo declarar `COMMITTED` cuando el puntero activo y el manifiesto de la toolchain apunten a una instalación verificada.
6. Conservar la versión anterior mientras esté referenciada o durante el periodo de rollback aprobado.

En Linux, `rename()` puede reemplazar atómicamente el destino si se cumplen las condiciones del sistema de archivos; mantener origen y destino en el mismo filesystem evita tratar un movimiento entre volúmenes como si tuviera las mismas propiedades. La atomicidad de visibilidad no equivale por sí sola a durabilidad ante corte eléctrico: se deben investigar `fsync` de archivos/directorios y el orden de persistencia para metadatos críticos. Referencia: [Linux rename(2)](https://man7.org/linux/man-pages/man2/rename.2.html).

En Windows, la documentación describe `ReplaceFile` y `MoveFileEx` con requisitos de handles y opciones diferentes. No extrapolar las garantías POSIX: implementar y probar un adaptador de promoción específico, con reemplazo del manifiesto/puntero y conservación de backup cuando corresponda. Referencia: [Microsoft — Moving and Replacing Files](https://learn.microsoft.com/en-us/windows/win32/fileio/moving-and-replacing-files).

SQLite es un ejemplo documentado de recuperación mediante journal: los datos se escriben y sincronizan antes del punto de commit, y al recuperar se decide si una transacción quedó completa o debe deshacerse. No implica que JWeb necesite SQLite; es un patrón para entender la persistencia crash-safe. Referencia: [SQLite — Atomic Commit](https://www.sqlite.org/atomiccommit.html).

### 7.14.6. Recuperación al volver a ejecutar la CLI

`doctor` debe ser diagnóstico y no destructivo. Proponer un comando explícito `jweb recover [operation-id]` para mostrar y reparar operaciones inconclusas. Antes de cualquier nueva operación mutadora, la CLI puede detectar operaciones previas y ofrecer recuperación segura; no ejecutar una limpieza destructiva silenciosa.

Política candidata por estado:

| Estado encontrado | Acción de recuperación propuesta |
|---|---|
| `DOWNLOADING` | Reanudar solo si sidecar, tamaño y validador permiten demostrar que los bytes corresponden al mismo artefacto; de lo contrario reiniciar/eliminar parcial. |
| `DOWNLOADED` | Verificar tamaño/hash antes de continuar. |
| `VERIFIED` | Reutilizar el archivo verificado y comenzar extracción en staging limpio. |
| `EXTRACTING` | Eliminar únicamente el staging de esa operación y repetir la extracción desde el archivo ya verificado; no intentar reanudar escritura de archivos individuales. |
| `VALIDATED` | Volver a comprobar manifiesto/archivos y completar promoción si la operación sigue siendo válida. |
| `PROMOTING` | Comparar la carpeta versionada, manifiesto y referencia activa; completar el commit o dejar una instalación válida sin activar. Nunca asumir que el último estado escrito describe perfectamente lo que llegó al disco. |
| `COMMITTED` / `CLEANUP_PENDING` | Verificar que la versión activa es válida y limpiar solo temporales pertenecientes a esa operación. |
| Journal truncado/desconocido | Poner la operación en cuarentena y mostrar diagnóstico; no borrar archivos arbitrariamente. |

La recuperación debe ser idempotente: ejecutar `recover` varias veces debe producir el mismo estado final, no duplicar toolchains ni borrar instalaciones válidas.

### 7.14.7. Locks y operaciones concurrentes

- Mantener un lock por toolchain/destino o por recurso compartido que se vaya a modificar; no bloquear todo el framework si dos proyectos usan recursos distintos.
- Preferir locks del sistema operativo al simple archivo con PID. El PID puede reutilizarse y la detección de procesos tiene carreras.
- El archivo de lock puede contener PID, inicio, versión y operación para diagnóstico, pero esa información no es por sí sola prueba suficiente para romper el lock.
- En Linux, `flock` es un lock advisory; su semántica puede diferir sobre NFS/SMB/CIFS. La compatibilidad con filesystem de red debe quedar documentada o fuera del soporte inicial.
- Implementar una abstracción multiplataforma y probar exclusión mutua en Linux, Windows y macOS antes de aprobar el mecanismo concreto.

Referencias: [Linux flock(2)](https://man7.org/linux/man-pages/man2/flock.2.html) describe locks advisory y sus consideraciones en CIFS/NFS; [Java ProcessHandle](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/lang/ProcessHandle.html) advierte que procesos y descendientes cambian asíncronamente y que sus consultas son snapshots.

### 7.14.8. Procesos hijos y cancelación

La CLI puede invocar Node, npm/pnpm, Maven/Gradle, Native Image y utilidades del SO. Al cancelar una operación no basta con terminar el proceso Java padre si quedan procesos descendientes activos.

**Propuesta:** un supervisor de procesos por plataforma:

- Iniciar procesos de build bajo un grupo/sesión o contenedor de procesos que pertenezca a la operación.
- Enviar primero una señal de terminación normal y permitir un periodo de gracia.
- Si no terminan, finalizar únicamente el grupo creado por JWeb.
- No matar procesos del usuario ajenos a la operación.
- Registrar comandos, PID/identificadores, duración y código de salida sin exponer secretos de argumentos/entorno.

En Windows, Job Objects permiten administrar procesos asociados como unidad y terminarlos conjuntamente (`TerminateJobObject`); los procesos hijos se incorporan normalmente al job salvo configuración de breakaway. Referencia: [Microsoft — Job Objects](https://learn.microsoft.com/en-us/windows/win32/procthread/job-objects).

Java `ProcessHandle.descendants()` entrega un snapshot y documenta que los procesos se crean/terminan asíncronamente; no asumir que una única enumeración de descendientes captura cualquier carrera. Referencia: [Java SE 25 ProcessHandle](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/lang/ProcessHandle.html).

En Unix se debe investigar grupo de procesos/sesión; no asumir que `destroyForcibly()` sobre el proceso padre elimina por sí solo todos los procesos hijos. En todos los sistemas, Ctrl+C debe producir cancelación visible y un código de salida consistente; SIGKILL/corte eléctrico se cubren mediante recuperación posterior.

### 7.14.9. Fallos y respuesta esperada

| Fallo | Respuesta obligatoria propuesta |
|---|---|
| DNS, timeout, conexión perdida | Informar etapa; reintentar con límites; conservar parcial solo si se puede reanudar de forma verificada. |
| Proxy/TLS/autenticación | Mensaje accionable; no desactivar validación TLS ni imprimir secretos. |
| Cancelación del usuario | Detener transferencias y procesos hijos; marcar operación cancelada; conservar solo temporales reanudables. |
| Falta de espacio en descarga | No activar; registrar bytes parciales; permitir reanudar o descartar. |
| Falta de espacio durante extracción | Eliminar staging de la operación o dejarlo para recuperación; versión anterior intacta. |
| Hash/firma incorrectos | Rechazar artefacto y no ejecutar/extractar; registrar incidente; no reintentar ilimitadamente el mismo artefacto. |
| Archivo comprimido malformado o ruta insegura | Rechazar y aislar; no escribir fuera de staging. |
| Permiso denegado/archivo bloqueado | Reportar ruta y permiso/handle; no escalar privilegios automáticamente. |
| Dos `jweb setup` simultáneos | Lock/espera o error claro; jamás extraer/promover simultáneamente la misma versión. |
| Caída durante promoción | Resolver mediante manifiesto, journal y referencia activa; no asumir éxito/fallo por el último mensaje visible. |
| Proceso hijo bloqueado | Mostrar proceso/etapa; ofrecer cancelación; después finalizar solo procesos asociados a la operación. |
| Journal incompleto/corrupto | Poner en cuarentena; inspeccionar árbol gestionado; no eliminar toolchains válidas. |

### 7.14.10. Seguridad del actualizador y cadena de suministro

Hash e integridad son necesarios, pero un hash descargado desde el mismo canal comprometido que el binario no constituye por sí solo una raíz de confianza suficiente.

La distribución de JWeb debería usar un manifiesto de artefactos autenticado criptográficamente. El diseño debe considerar:

- firma del manifiesto y una raíz de confianza distribuida por canal independiente;
- hashes y longitudes por artefacto/plataforma;
- versiones monotónicas para evitar rollback;
- expiración de metadatos para limitar ataques freeze;
- rotación/revocación de claves;
- límites de tamaño para metadata y artefactos;
- posibilidad de mirrors sin perder la verificación.

TUF ofrece una especificación madura para firmas por roles, threshold de claves, hashes, versiones, expiración, mirrors y defensa ante ataques de rollback/freeze/mix-and-match. No se decide todavía implementar el protocolo completo: evaluar clientes/librerías disponibles y coste de integración. Para el MVP, al menos firmar metadata de release independiente del archivo y diseñar el formato para poder evolucionar hacia TUF. Referencias: [TUF Specification](https://theupdateframework.github.io/specification/latest/) y [TUF security goals](https://theupdateframework.github.io/specification/latest/#goals-for-protecting-against-specific-attacks).

La extracción de archivos no confiables debe prevenir traversal y enlaces maliciosos como se indica en 7.14.4.

### 7.14.11. Pruebas de inyección de fallos

La recuperación no se validará solo mediante pruebas unitarias. Se necesitan pruebas que interrumpan operaciones reales en puntos concretos:

- terminar el proceso durante cada transición de estado;
- cancelar descarga en distintos porcentajes;
- cortar la red y reanudar con ETag idéntico;
- simular ETag cambiado o servidor que ignore Range;
- corromper un byte del archivo final para forzar fallo SHA-256;
- truncar el archivo y sidecar del journal;
- llenar una partición/volumen de prueba durante descarga y extracción;
- provocar archivo inválido, Zip Slip, enlace fuera del staging y archivo comprimido con expansión excesiva;
- ejecutar dos instalaciones de la misma toolchain en paralelo;
- bloquear un archivo en Windows durante la promoción;
- terminar procesos hijos y comprobar que no quedan huérfanos;
- simular reinicio de VM entre promoción y actualización del puntero;
- repetir `recover` varias veces y verificar idempotencia.

Invariantes de cada test:

1. nunca hay una versión incompleta marcada como activa;
2. una versión previa válida sigue disponible si la actualización no se confirma;
3. ninguna extracción escribe fuera del staging;
4. ninguna herramienta hija queda ejecutándose después de una cancelación completada, salvo que la plataforma indique que no se pudo terminar y se reporte explícitamente;
5. el usuario puede repetir la operación sin limpiar manualmente directorios internos;
6. las operaciones ambiguas se conservan para inspección en lugar de borrarse.

La experiencia de SQLite muestra que los fallos durante commits y cortes de energía pueden revelar errores no encontrados mediante revisión de código solamente. JWeb debe tener pruebas de crash/fault injection antes de afirmar que la recuperación es robusta. Referencia: [SQLite — Atomic Commit and crash testing](https://www.sqlite.org/atomiccommit.html).

### 7.14.12. Límites y decisiones aún abiertas

- No se puede garantizar cleanup inmediato tras SIGKILL, caída del sistema o pérdida de energía; se garantiza detección y recuperación posterior.
- El preflight de espacio es una estimación, no una reserva; otra aplicación puede consumir espacio durante la operación.
- La reanudación HTTP depende de soporte Range y validadores correctos; no se debe concatenar contenido remoto sin validar identidad.
- La atomicidad visible de rename no garantiza por sí sola persistencia física tras corte eléctrico. Determinar el nivel de fsync/durabilidad que se necesita y su coste por OS/filesystem.
- Definir el formato final del journal y la estrategia de migración de su esquema.
- Definir locks multiplataforma y límites del soporte en NFS/SMB/volúmenes sincronizados.
- Definir el tiempo de gracia y política de terminación de procesos hijos.
- Decidir política de retención/rollback y cuándo se puede eliminar la versión anterior.
- Decidir si el actualizador de CLI se implementa en MVP o se mantiene como instalación manual mediante bootstrapper externo.
- Evaluar TUF o alternativa firmada para metadata de releases y toolchains.
- Definir comportamiento ante antivirus/Defender, archivos en uso, cuarentena de macOS y permisos corporativos.
- No hay aún implementación ni test pass; todas las decisiones de esta sección son propuestas por validar.



## 7.15. Política de descargas parciales y reanudación — investigación del 23-12-2026 — Fase 2 (Post-MVP)

> **Decisión del usuario (23-12-2026): APROBADA para el MVP.** Se autoriza la reanudación únicamente con ETag fuerte + If-Range; cuando no exista un ETag fuerte o no pueda probarse la continuidad del mismo recurso, la descarga se reinicia desde cero. La aprobación fija la política, no su implementación ni su conformidad en pruebas.

**Objetivo:** reducir descargas repetidas de artefactos grandes sin arriesgar la integridad de las toolchains. La reanudación es una optimización de transferencia; nunca sustituye la autenticación del catálogo ni la verificación criptográfica del artefacto completo.

**Estado:** política aprobada por el usuario el 23-12-2026 para el MVP. La aprobación fija el comportamiento funcional descrito en esta sección; no significa que esté implementado ni que las pruebas hayan pasado.

### 7.15.1. Política aprobada para el MVP

1. Descargar los artefactos gestionados por JWeb en streaming a un archivo parcial aislado (`.part`), asociado a un sidecar/journal de operación.
2. Conservar el parcial tras errores transitorios y cancelaciones controladas únicamente cuando se pueda reanudar de manera segura y esté asociado a un artefacto/versionado esperado.
3. En el MVP, permitir reanudación HTTP solo cuando exista un `ETag` fuerte y pueda enviarse con `If-Range`. No usar ETag débil (`W/`) ni `Last-Modified` como fallback inicial. RFC 9110 permite una fecha HTTP como validador If-Range solo si es fuerte y no hay ETag; se propone omitir ese caso al inicio para reducir ambigüedad y complejidad.
4. `Accept-Ranges: bytes` es informativo, no una garantía. Su ausencia no impide intentar una petición Range cuando existe un ETag fuerte; su presencia tampoco garantiza que la siguiente respuesta sea parcial.
5. Solicitar `Accept-Encoding: identity` y evitar transformaciones automáticas de contenido, para que los offsets y longitudes correspondan a los bytes del artefacto descargado.
6. Verificar siempre el tamaño y el SHA-256 del archivo completo contra metadatos confiables antes de extraerlo o ejecutarlo. El ETag solo ayuda a verificar continuidad de la representación; no es una firma ni reemplaza el hash esperado.
7. Si no hay validador fuerte, no reanudar: descartar el parcial al cancelar/fallar y comenzar una descarga completa en el siguiente intento.
8. No implementar descargas paralelas por rangos en el MVP. Usar una secuencia de un solo rango contiguo simplifica escrituras, validación y recuperación.

### 7.15.2. Identidad y confianza del artefacto

La autoridad de identidad debe proceder de un catálogo/manifiesto confiable, no del sidecar ni de un checksum descargado desde el mismo canal sin autenticación independiente.

El registro confiable del artefacto debería incluir como mínimo:

- identificador estable del artefacto y proveedor;
- versión exacta;
- SO, arquitectura y formato;
- tamaño esperado en bytes;
- SHA-256 esperado;
- procedencia y URL/asset locator canónico;
- información de firma/autenticación del catálogo.

TUF es una referencia especialmente adecuada: los metadatos de targets pueden proporcionar longitud y hashes, están firmados por roles del repositorio y el cliente verifica el artefacto frente a esos metadatos. La integración completa de TUF permanece pendiente; sin embargo, el diseño no debe impedir adoptarla. Alternativamente, cualquier catálogo inicial debe tener una raíz de confianza y metadatos autenticados equivalentes, no depender de un hash recibido sin autenticar junto al binario.

El sidecar es estado operativo no confiable. Puede almacenar la versión del esquema, identificador del artefacto, tamaño real observado, ETag fuerte, identidad del recurso HTTP, fecha de última actividad y ruta parcial. No debe poder modificar el hash esperado confiable ni convertir por sí solo un archivo parcial en una instalación válida.

No persistir tokens, credenciales, cookies ni URLs de descarga firmadas con parámetros secretos. Guardar un identificador estable del asset y resolver una URL de descarga actual al reanudar. Si no se puede establecer que la nueva URL representa el mismo recurso al que pertenece el ETag, reiniciar desde cero.

### 7.15.3. Reglas de respuesta HTTP

**Antes de solicitar red:** medir el tamaño real del `.part`. Si coincide exactamente con la longitud confiable esperada, calcular SHA-256 localmente primero: si coincide, recuperar el artefacto completo sin descargar; si no coincide, descartar el parcial y comenzar de cero. Si el tamaño es mayor que el esperado, descartar el parcial.

**Solicitud de reanudación:** enviar `Range: bytes=<offset>-` junto con `If-Range: <strong-etag>`; `offset` debe ser el tamaño real del archivo `.part`, no confiar exclusivamente en un contador guardado en el sidecar.

- **`206 Partial Content`:** aceptar solo una respuesta de rango único con `Content-Range` válido en bytes, cuyo primer byte sea exactamente `offset`. Si el catálogo conoce el tamaño total, el total declarado debe coincidir. Si la respuesta contiene ETag, no debe contradecir el ETag fuerte guardado. Escribir exactamente los bytes del rango declarado; comprobar la longitud recibida. Si el servidor entrega solo una parte del resto, actualizar el offset a partir del tamaño real y continuar con un número de intentos acotado. Rechazar `multipart/byteranges` en el MVP.
- **`200 OK`:** el servidor ignoró Range o el validador If-Range no coincidió y devolvió una representación completa. Nunca anexar este cuerpo al parcial anterior. Tratarlo como una descarga nueva desde byte cero, reemplazando el parcial solo después de decidir que el anterior ya no es reutilizable; verificar tamaño y SHA-256 al finalizar.
- **`416 Range Not Satisfiable`:** no asumir que el archivo está completo. Si `Content-Range: bytes */N` y el tamaño local coincide con el tamaño confiable esperado, calcular SHA-256; aceptar únicamente si coincide. En cualquier otro caso, descartar/reiniciar desde cero. Esta es una comprobación de recuperación secundaria: normalmente un parcial cuyo tamaño ya coincide con el esperado se verifica localmente antes de hacer la petición Range.
- **Otros códigos/errores:** clasificar redirecciones, autenticación, rate limit, errores 4xx/5xx y timeout; no reintentar ilimitadamente. Los límites y backoff exactos quedan pendientes.

`Accept-Ranges` es una pista, no un contrato para futuras solicitudes. RFC 9110 permite a un cliente enviar Range aunque no haya recibido ese encabezado y advierte que incluso su presencia no garantiza que la siguiente respuesta sea parcial. RFC define `If-Range`, prohíbe usar ETag débil y explica que una condición no coincidente puede provocar que el servidor ignore Range y devuelva la representación completa. Referencias: RFC 9110 §§13.1.5 y 14; MDN HTTP Range Requests.

### 7.15.4. Casos de reanudación y descarte

| Situación | Política propuesta |
|---|---|
| Timeout, conexión perdida o DNS temporal; sidecar válido y ETag fuerte | Conservar `.part` y reanudar en el siguiente intento. |
| Ctrl+C/cancelación controlada; ETag fuerte y catálogo todavía válido | Conservar `.part`; mostrar que puede reanudarse. |
| Cancelación/fallo sin ETag fuerte | Eliminar parcial; no sirve para reanudación segura del MVP. |
| Sidecar inexistente, truncado o incompatible | No anexar; eliminar o poner en cuarentena el parcial y descargar desde cero. |
| La versión/hash/tamaño esperados cambiaron | Descartar parcial anterior y obtener el nuevo artefacto. |
| URL final/identidad del recurso cambió y no puede probarse continuidad | Reiniciar desde cero; no reutilizar ETag de otro recurso. |
| Respuesta `206` con rango incorrecto, total contradictorio o longitud inconsistente | Rechazar parcial/respuesta, no instalar y reiniciar como máximo según política acotada. |
| Hash final incorrecto | No extraer ni ejecutar; descartar el parcial completo y reportar fallo de integridad. No entrar en reintentos ilimitados. |
| Artefacto o metadata con firma inválida/expirada/rollback | Abortar; no intentar “arreglar” el hash ni descargar repetidamente la misma metadata. |
| Artefacto completo; caída antes de marcarlo como verificado | En recuperación, recalcular tamaño y hash; marcarlo verificado solo si coincide. |

### 7.15.5. Flujo de usuario propuesto

- `jweb setup` detecta automáticamente un parcial elegible del mismo artefacto y reanuda, mostrando versión, bytes descargados y bytes restantes aproximados.
- Si el parcial no cumple las condiciones de reanudación, explica por qué se descartará y comienza una descarga completa.
- `jweb doctor` informa de operaciones/parciales pendientes sin modificarlos.
- `jweb recover` lista operaciones incompletas y permite inspeccionarlas, reanudarlas cuando sean elegibles o descartarlas. La recuperación no debe borrar automáticamente un parcial ambiguo.
- `jweb clean --downloads` permite al usuario eliminar descargas parciales/caché de descargas sin tocar toolchains instaladas ni cachés de Maven/Gradle/npm/pnpm.

Los nombres y comandos son propuestas, no interfaz CLI aprobada.

### 7.15.6. Retención y espacio de almacenamiento

Conservar parciales mejora la experiencia con conexiones inestables, pero puede dejar archivos grandes ocupando espacio indefinidamente. Por eso se requiere una política de retención antes de lanzar la función:

- caducidad por inactividad;
- límite total de bytes de parciales retenidos;
- opción explícita para limpiar descargas;
- limpieza de parciales corruptos/inelegibles;
- nunca borrar una descarga que esté bloqueada por una operación activa;
- reporte del tamaño recuperable en `jweb doctor` o un comando de caché.

No fijar todavía TTL, cuota global ni cuotas por artefacto. Requieren medición de tamaños reales y una decisión del responsable.

### 7.15.7. Referencias y lecciones

- RFC 9110 §13.1.5: `If-Range` requiere comparación fuerte para ETag; los ETag débiles no se pueden usar. Un validador no coincidente hace que el servidor ignore Range y envíe la representación completa.
- RFC 9110 §14: define Range, `Accept-Ranges` y `Content-Range`; la presencia de `Accept-Ranges` no garantiza una respuesta parcial futura y el cliente puede enviar Range sin haberlo recibido.
- MDN HTTP Range Requests: describe `206`, `200` cuando Range no se admite o el validador cambia, y `416` fuera de rango.
- TUF 1.0.37: los metadatos de targets incluyen longitud y hashes; el cliente verifica el artefacto descargado contra esos metadatos autenticados. Esto inspira la separación entre estado parcial y metadata confiable.
- Go toolchains/modules: Go puede descargar toolchains por versión y comprueba módulos/toolchains contra hashes de `go.sum`/checksum database; se toma como referencia de integridad y selección de toolchain, no como evidencia de que Go implemente exactamente esta política HTTP de reanudación.

Fuentes: [RFC 9110 §13.1.5 If-Range](https://www.rfc-editor.org/rfc/rfc9110.html#section-13.1.5), [RFC 9110 §14 Range Requests](https://www.rfc-editor.org/rfc/rfc9110.html#section-14), [RFC 9110 §14.4 Content-Range](https://www.rfc-editor.org/rfc/rfc9110.html#section-14.4), [MDN HTTP Range Requests](https://developer.mozilla.org/en-US/docs/Web/HTTP/Guides/Range_requests), [TUF Specification — target metadata](https://theupdateframework.github.io/specification/latest/#targets), [Go toolchains](https://go.dev/doc/toolchain), [Go Modules Reference — authentication](https://go.dev/ref/mod#authenticating).

### 7.15.8. Pruebas específicas requeridas

- Descargar un artefacto y cancelar en varios offsets; reanudar con el mismo ETag y comprobar que no hay bytes duplicados ni omitidos.
- Reanudar con ETag cambiado: servidor devuelve `200`; comprobar que el cuerpo se escribe desde byte cero y jamás se concatena.
- Reanudar ante un servidor que ignora Range y devuelve `200` sin If-Range.
- Recibir `206` con Content-Range que empieza antes/después del offset; rechazar.
- Recibir `206` con total diferente al tamaño del catálogo; rechazar.
- Recibir ETag débil; no reanudar.
- Sin ETag; reiniciar desde cero después de fallo/cancelación.
- ETag igual pero bytes corruptos; SHA-256 final debe impedir la instalación.
- Encontrar `.part` cuyo tamaño ya coincide con la longitud confiable antes de reanudar; validar SHA-256 local y evitar una solicitud HTTP innecesaria si coincide.
- Recibir `416` con `.part` igual al tamaño esperado y hash correcto; recuperar como artefacto completo.
- Recibir `416` con tamaño incorrecto o hash incorrecto; reiniciar/descartar.
- Simular cambio de URL firmada o destino de redirect; no persistir credenciales y no reutilizar ETag si la identidad del recurso no coincide.
- Corromper o eliminar sidecar; no confiar en parcial sin metadata recuperable.
- Ejecutar dos descargas del mismo artefacto; solo un escritor puede usar el `.part`.
- Simular falta de espacio durante reanudación y comprobar que la versión activa queda intacta.
- Probar que `clean --downloads` no elimina toolchains activas ni cachés de gestores externos.

### 7.15.9. Decisiones pendientes

- Definir el formato y raíz de confianza del catálogo de toolchains; valorar TUF frente a un manifiesto firmado más pequeño.
- Definir TTL y cuotas de retención de parciales.
- Definir límites de timeout, retries y backoff por clase de error.
- Definir el tratamiento exacto de redirect/cambio de CDN y la identidad estable de asset.
  - Observación del 23-12-2026 (PoC, ver 7.17.15): ambos prototipos rechazan cualquier redirect. Es un parámetro del prototipo, no una política aprobada; el asunto sigue PENDIENTE DE DECISIÓN.
- Definir la persistencia del sidecar/journal y la frecuencia de sincronización a disco.
- Decidir si `recover` y `clean --downloads` entran en MVP o si la recuperación inicial queda integrada en `setup`/`doctor`.

**La política de reanudación ETag fuerte + If-Range está aprobada para el MVP.** Permanecen pendientes la implementación, las pruebas de integración/fallos y las decisiones operativas enumeradas en esta sección.


## 7.16. Catálogo confiable de toolchains y procedencia de artefactos — investigación del 23-12-2026 — Fase 2 (Post-MVP)

> **Estado:** investigación y diseño propuesto. No se ha aprobado todavía TUF como implementación obligatoria, el cliente que verificará sus metadatos, el esquema del catálogo, los proveedores de cada toolchain ni una política final de firma de artefactos. Esta sección amplía el pendiente de 7.15.9: la identidad de una descarga debe proceder de metadatos autenticados.

**Objetivo:** que la CLI pueda resolver una herramienta concreta para un SO/arquitectura, conocer de antemano qué artefacto debe descargar y verificarlo antes de extraerlo o ejecutarlo. El catálogo no debe convertirse en un sistema de ejecución de scripts remotos ni depender de consultar APIs dinámicas de proveedores cada vez que se instala.

### 7.16.1. Separar catálogo, confianza y artefacto

La arquitectura debe distinguir tres capas:

1. **Catálogo JWeb:** inventario curado de herramientas, versiones, canales, plataformas, licencias, procedencia y artefactos admitidos. Es información descriptiva y declarativa.
2. **Metadatos de confianza:** establecen quién puede aprobar/publicar el catálogo, su versión, integridad, vigencia y reglas de rotación de claves. TUF es la referencia de investigación principal.
3. **Artefacto descargado:** archivo concreto (`tar.gz`, `zip`, MSI, etc.) cuya longitud y SHA-256 deben coincidir con la metadata autenticada antes de extraerlo.

No confundir:

- HTTPS protege el transporte, pero no sustituye una raíz de confianza para el catálogo.
- SHA-256 detecta que los bytes no coinciden con un valor esperado; no demuestra por sí solo quién publicó ese valor.
- Una firma del proveedor demuestra la procedencia según la clave confiable de ese proveedor, pero requiere validar correctamente esa clave y el material de firma.
- La firma de metadatos TUF demuestra que el repositorio JWeb aprobó ese target bajo sus claves/roles. No convierte automáticamente una descarga sin firma upstream en una publicación firmada por el proveedor original.
- Un ETag HTTP es un validador de representación para reanudación; no es una firma ni una identidad criptográfica del proveedor.

La cadena de confianza propuesta es: raíz TUF incorporada en la CLI → metadatos TUF validados → registro de catálogo aprobado → URL/asset exacto → descarga → longitud + SHA-256 → verificación upstream adicional cuando exista → extracción aislada → validación funcional incorporada en la CLI.

### 7.16.2. TUF como referencia para metadatos autenticados

La especificación TUF consultada es la versión 1.0.37, modificada el 08-10-2026. Define cuatro roles top-level requeridos y permite delegaciones:

| Rol | Responsabilidad relevante para JWeb |
|---|---|
| Root | Establece las claves autorizadas para los demás roles y el umbral de firmas requerido. Es la raíz inicial de confianza y permite rotación controlada. |
| Targets | Declara qué targets son confiables; su metadata puede registrar longitud y hashes de cada artefacto. Puede delegar confianza para subconjuntos. |
| Snapshot | Identifica versiones/hashes del conjunto de metadata de targets y evita combinar vistas inconsistentes del repositorio. |
| Timestamp | Publica con frecuencia una referencia firmada al snapshot y expira pronto; ayuda a detectar replay/freeze de metadata antigua. |

TUF también protege contra ataques de rollback mediante versiones monotónicas y contra ataques de freeze mediante expiración. Su modelo separa claves/roles con distintas responsabilidades para limitar el impacto de una clave comprometida. Referencias oficiales: documentación de roles y especificación completa en 7.16.10.

**Propuesta para JWeb, no decisión aprobada:**

- Incorporar una raíz inicial confiable en cada distribución de la CLI; no usar Trust-on-First-Use para aceptar la primera clave descargada desde el mismo servidor.
- Mantener separadas las claves/roles de root, targets, snapshot y timestamp.
- Proteger las claves raíz fuera de línea y evaluar umbral multi-firma para operaciones raíz. No fijar aún 2-de-3 ni otro umbral.
- Mantener los artefactos estáticos en CDN/mirrors, pero no confiar en el mirror para decidir el hash aceptado.
- Si la metadata TUF está expirada, tiene firma inválida o representa rollback, fallar de forma cerrada para instalaciones/actualizaciones nuevas. No degradar silenciosamente a metadata sin firma.
- Una interrupción de red no debe borrar toolchains ya instaladas ni impedir ejecutar herramientas previamente verificadas. La política offline para reinstalar desde caché y para proyectos bloqueados sigue pendiente.
- No implementar una variante criptográfica propia ni una versión incompleta del protocolo por conveniencia.

### 7.16.3. Hallazgo sobre clientes TUF en Java

La página oficial de inicio de TUF lista como implementaciones de referencia `python-tuf`, `go-tuf`, `tuf-js` y `rust-tuf`, y como implementaciones de terceros `php-tuf` y `tough` (AWS Labs). Esa lista no presenta una implementación Java generalista.

Existe, no obstante, `sigstore-java`, que anuncia integración TUF para administrar raíces de confianza de Sigstore. La documentación pública limita su API estable principalmente a `KeylessSigner` y `KeylessVerifier`; su verificación consulta por defecto el repositorio TUF de Sigstore y la modalidad offline necesita una raíz confiable en caché o personalizada. Por tanto, no debe suponerse que su integración sea una API genérica lista para verificar cualquier repositorio de toolchains.

El tablero oficial de conformidad TUF fue actualizado el 23-12-2026 a las 02:00 UTC. La fotografía visible en esa fecha es:

| Cliente indicado por el tablero | Aprobadas | Fallidas | Skipped | Xfailed | Porcentaje publicado |
|---|---:|---:|---:|---:|---:|
| `python-tuf` | 119 | 0 | 0 | 0 | 100 % |
| `go-tuf` | 117 | 0 | 0 | 2 | 98 % |
| `tuf-js` | 119 | 0 | 0 | 0 | 100 % |
| `sigstore-java` | 94 | 0 | 0 | 25 | 79 % |
| `sigstore-rust` | 119 | 0 | 0 | 0 | 100 % |

Los dos `xfailed` de `go-tuf` corresponden a las pruebas RSA-PSS SHA-384 y SHA-512. Los 25 `xfailed` de `sigstore-java` incluyen casos de interoperabilidad, nombres de roles inusuales, delegaciones y búsqueda de targets. `Xfailed` no equivale a una prueba fallida ni debe sumarse a `Skipped`. El tablero mide un conjunto concreto de casos de conformidad; no es una certificación global de seguridad, mantenimiento, integración Native Image ni experiencia de instalación. `sigstore-rust` es el cliente TUF integrado en el proyecto Sigstore Rust; no debe confundirse con cualquier crate Rust que lleve el nombre TUF.


**Consecuencia de arquitectura:** mantener un límite `TrustedCatalogClient` independiente del resto de la CLI. Antes de seleccionar una implementación, comparar:

- `sigstore-java`: explorar si las APIs actuales permiten verificar el repositorio/metadata general de JWeb sin depender de internals inestables; ejecutar pruebas de conformidad aplicables y comprobar compatibilidad con GraalVM Native Image.
- `go-tuf` o `rust-tuf`: evaluar un helper nativo incorporado en la distribución de la CLI, o una CLI implementada en ese lenguaje. Añade un lenguaje al código de herramientas, pero no tiene por qué añadir un runtime ni una instalación al usuario final.
- `tuf-js`: no convertir Node.js en requisito del bootstrapper/instalador; su uso directo solo sería razonable si queda encapsulado en una fase que ya requiera Node, lo cual no resuelve el arranque inicial.

No se ha identificado en esta investigación una biblioteca Java generalista y oficialmente listada por TUF. Esto no demuestra que no exista otra implementación comunitaria; cualquier candidata deberá evaluarse por mantenimiento, licencia, API pública, cobertura del spec, pruebas de conformidad y compatibilidad Native Image. La decisión del lenguaje de la CLI permanece abierta.

### 7.16.4. Estructura propuesta del catálogo

El catálogo debe ser declarativo, versionado y generado/revisado antes de publicación. La CLI solo consume registros que pasaron validación de esquema y autenticación.

Campos conceptuales para cada herramienta:

- `toolId`: identificador estable (por ejemplo, `graalvm-community`, `node`, `maven`, `gradle`).
- `vendor`: entidad proveedora y URL oficial del proyecto.
- `releaseVersion`: versión exacta; nunca una etiqueta flotante como `latest` dentro del artefacto.
- `channel`: clasificación (`lts`, `stable`, `preview`, `deprecated` o equivalente), cuyo alias debe resolverse a una versión exacta.
- `supportStatus`: estado de soporte/mantenimiento de esa versión.
- `releaseDate` y, cuando se conozca, `endOfSupport`.
- `licenseId`/identificador SPDX cuando sea inequívoco, `licenseUrl` y una nota sobre aceptación/redistribución.
- `artifacts`: lista de artefactos compatibles, cada uno con identificador inmutable.

Campos conceptuales por artefacto:

- `artifactId` y asociación con `toolId` + versión exacta.
- `os`, `architecture`, `abi` y condiciones adicionales relevantes (por ejemplo, glibc/musl, versión mínima de Windows/macOS o variante Linux).
- `archiveFormat`/compresión y `sizeBytes` esperado.
- URL canónica HTTPS y mirrors opcionales; todos deben entregar exactamente el mismo artefacto indicado por longitud y SHA-256.
- `sha256` del archivo descargable.
- `upstreamVerification`: tipo de verificación adicional disponible (por ejemplo, OpenPGP detached signature, checksum firmado, Sigstore bundle/attestation, o ausencia documentada de firma independiente).
- referencia a release/tag/asset y página de procedencia del proveedor.
- perfil de extracción (raíz de archivo esperada/strip root) sujeto a validación segura.
- `validationProfile` que selecciona lógica de validación incorporada en la CLI, no un script remoto.
- dependencias de ejecución del sistema y notas de compatibilidad, separadas de las dependencias de build.

Los nombres anteriores son un modelo para diseñar el esquema; no son todavía una definición de JSON/YAML/TOML ni un contrato de API aprobado.

### 7.16.5. Catálogo de datos, no motor de scripts

La metadata de un proveedor externo nunca debe poder indicar un comando shell arbitrario para ejecutar antes o después de instalar.

La instalación debe utilizar código de validación incorporado y perfiles conocidos por la CLI, con operaciones limitadas como descargar, verificar, extraer, comprobar un ejecutable/versión y registrar la instalación.

No usaría un modelo de plugins de instalador tipo `asdf` dentro del MVP: sus plugins son repositorios Git con scripts ejecutables para listar, descargar e instalar versiones; son flexibles, pero amplían la superficie de ejecución de código externo. Si en el futuro se permite una extensión de proveedor, requerirá diseño de confianza, revisión y permisos separado del catálogo declarativo.

La CLI debe rechazar:

- esquemas desconocidos o versiones incompatibles;
- URLs no HTTPS, salvo una excepción de mirror documentada y explícita para entornos empresariales;
- artefactos sin tamaño/hash autenticados;
- rutas de extracción inseguras;
- una combinación SO/arquitectura/ABI que no esté declarada;
- registros con licencia/procedencia requeridas ausentes;
- metadata caducada, con firmas inválidas o rollback.

No debe ejecutar un `install.sh`, `post_install`, `pre_install`, PowerShell o script descargado desde un registro de toolchains.

### 7.16.6. Política de versiones, canales y reproducibilidad

- El catálogo puede mostrar canales como `stable` o `lts`, pero un canal es un selector, no una identidad de artefacto.
- Al crear o actualizar un proyecto, el selector debe resolverse a una versión concreta y persistirla en el lockfile de JWeb.
- Una compilación reproducible debe leer la versión exacta y el `artifactId`/SHA-256 bloqueados, no resolver otra vez `latest`.
- El lockfile de JWeb fija toolchains y sus artefactos; no reemplaza `package-lock.json`, `pnpm-lock.yaml` ni las estrategias de locking de Maven/Gradle para las dependencias del proyecto.
- Actualizar un canal no debe cambiar por sí solo los proyectos existentes. El usuario ejecuta una acción explícita de actualización que modifica el lockfile.
- Una versión retirada por vulnerabilidad debe marcarse como revocada/retirada en metadata autenticada; la conducta exacta con proyectos bloqueados y builds históricos requiere política explícita.
- Conservar versiones exactas conocidas permite reproducibilidad, pero no significa que deban seguir recomendándose versiones con vulnerabilidades.

### 7.16.7. Ejemplos upstream y lecciones para el catálogo

| Proveedor/herramienta | Evidencia disponible | Lección para JWeb |
|---|---|---|
| Node.js | Los releases incluyen `SHASUMS256.txt`; las versiones de release tienen firma detached del archivo de sumas por una persona autorizada. | Verificar primero firma de sumas con claves del proyecto y luego SHA-256 del artefacto. Gestionar indisponibilidad temporal de la firma como fallo cerrado, no omitirla. |
| Eclipse Temurin / Adoptium | Su API devuelve link, checksum y `signature_link`; el proveedor documenta verificación GPG. | Se puede usar API upstream en el proceso de mantenimiento del catálogo, pero la CLI debe consumir una entrada ya fijada/autenticada por JWeb. |
| Apache Maven | Publica checksums SHA-512 y firmas PGP `.asc` para releases; Apache advierte que el hash por sí solo no autentica el origen. | Mantener verificación OpenPGP y el pin de SHA-256/512 cuando corresponda; guardar referencia a la clave/fingerprint de release manager aprobada. |
| Gradle | Wrapper admite `distributionSha256Sum` y verificación de `gradle-wrapper.jar`; la validación de distribución requiere configurar el checksum. | Los templates Maven/Gradle deben generar wrappers fijados y completar checksums. Nunca asumir que el Wrapper los verifica por defecto. |
| GraalVM Community | Publica releases/activos por plataforma en GitHub; la página de release puede mostrar tag/commit verificado. | Distinguir firma/verificación del tag de una firma detached del archivo binario. Fijar longitud y SHA-256 exactos en metadata JWeb y documentar qué evidencia upstream se comprobó para cada release. |

El catálogo JWeb debe incluir solamente artefactos que la persona o proceso de mantenimiento haya revisado. Las APIs de proveedores son fuentes de ingestión, no una autorización automática de instalación.

### 7.16.8. Publicación, cambios y roles de mantenimiento

Propuesta de proceso de actualización del catálogo:

1. Un PR añade o actualiza una versión y los artefactos de plataforma.
2. La automatización consulta upstream y obtiene enlaces, firmas, checksums, tamaños, release date y licencia/procedencia cuando existan.
3. Una verificación independiente comprueba firma upstream y calcula el hash del archivo publicado.
4. La metadata revisada se compara con el release oficial y se aprueba mediante revisión humana.
5. CI valida esquema, duplicados, solapamiento de plataformas, URLs, licencias, hashes y cobertura de activos.
6. Una fase de publicación genera metadata TUF y la firma con los roles correspondientes.
7. La publicación hace disponibles los metadatos y los artefactos sin requerir que la CLI consulte el API del proveedor.

No aprobar todavía número de revisores, umbrales de firmas, proveedor de custodia de claves, rotación, expiraciones exactas ni automatización de publicación. TUF permite separar roles; el modelo operativo del proyecto debe definirse con la capacidad real de sus mantenedores.

### 7.16.9. Lockfile de toolchains y comandos propuestos

Se propone un archivo separado, por ejemplo `jweb.lock`, que guarde:

- versión de formato del lockfile;
- versión/revisión de catálogo autenticada;
- tool IDs y versiones exactas;
- `artifactId` seleccionado para SO/arquitectura/ABI;
- tamaño y SHA-256 esperados;
- proveedor y licencia/referencia de artefacto;
- configuración de toolchain elegida (por ejemplo, Maven o Gradle y versión exacta; Node y package manager cuando se administren).

No almacenar tokens, cookies, credenciales, URLs firmadas ni secretos. El lockfile no debe considerarse firma: sus valores se contrastan con metadata TUF/catálogo confiable.

Comandos candidatos, no aprobados:

- `jweb catalog verify`: actualizar/verificar metadata de catálogo.
- `jweb toolchain list`: mostrar herramientas y versiones disponibles.
- `jweb toolchain info <tool>@<version>`: mostrar plataformas, tamaños, licencia y confianza/procedencia.
- `jweb toolchain install <tool>@<version>`: instalar una versión exacta.
- `jweb setup --locked`: preparar exclusivamente las toolchains declaradas en `jweb.lock`.
- `jweb toolchain update`: proponer/ejecutar cambios explícitos al lockfile.

Los comandos no deben descargar una toolchain hasta resolver todos los checks de compatibilidad y confianza. Deben mostrar por qué una versión o plataforma se rechaza.

### 7.16.10. Pruebas de catálogo y cadena de confianza

Antes de aceptar esta arquitectura deberán existir pruebas automatizadas para:

- firma inválida de root/targets/snapshot/timestamp;
- firma insuficiente respecto del threshold;
- metadata expirada;
- metadata con número de versión inferior (rollback);
- snapshot que no coincide con los hashes/versiones de targets;
- target ausente, tamaño incorrecto o SHA-256 incorrecto;
- catálogo con `schemaVersion` no soportado;
- artifact ID duplicado o ambiguo;
- plataforma/arquitectura/libc incompatible;
- licencia/procedencia obligatoria incompleta;
- URL no permitida o mirror que entrega bytes diferentes;
- proveedor actualiza API/asset mientras el catálogo sigue fijado a otra versión;
- canal `stable` cambia, pero `jweb.lock` conserva la versión exacta;
- clave de firma upstream rotada o revocada;
- versión de toolchain retirada por seguridad;
- actualización de root por pasos, recuperación tras interrupción y metadata de snapshot/timestamp inconsistente.

La conformidad TUF de la biblioteca cliente seleccionada debe probarse contra la suite aplicable; no basta con que el proyecto declare que integra TUF.

### 7.16.11. Decisiones pendientes y próximos pasos

1. Elegir formato de fuente del catálogo y formato firmado generado para consumo de CLI.
2. Elegir cliente TUF/implementación de verificación; comparar `sigstore-java`, helper `go-tuf`/`rust-tuf` y compatibilidad con Native Image.
3. Decidir si se usa TUF completo desde la primera versión del instalador o si el prototipo se limita a probar la integración antes de declarar soporte.
4. Definir raíz inicial, custodia de claves, umbral y rotación.
5. Definir caducidad de metadata y comportamiento offline para un `jweb.lock` ya existente.
6. Definir proveedores/distribuciones oficiales y upstream verification por cada toolchain (GraalVM, JDK alternativo, Node, Maven, Gradle y package managers).
7. Definir política de versiones LTS/stable/preview, EOL y revocaciones.
8. Definir esquema exacto de `jweb.lock` y política de actualización.
9. Definir mirrors, redirecciones HTTPS y allowlist de hosts.
10. Confirmar cómo se integran Maven Wrapper y Gradle Wrapper para que sus JAR/distribuciones queden fijados con checksum desde las plantillas.

**Siguiente paso recomendado:** comparar el coste y viabilidad de las tres rutas de verificación TUF —Java/Sigstore, helper Go/Rust o cambio del lenguaje de CLI— antes de fijar una arquitectura. No construir un protocolo criptográfico casero ni permitir scripts arbitrarios en el catálogo.

### 7.16.12. Fuentes de la investigación

- [TUF Specification 1.0.37](https://theupdateframework.github.io/specification/latest/) — roles, formato, expiración, rollback, freeze y flujo de cliente.
- [TUF — Roles and metadata](https://theupdateframework.org/docs/metadata/) — Root, Targets, Snapshot y Timestamp.
- [TUF — Getting started / implementation list](https://theupdateframework.com/docs/getting-started/) — implementaciones de referencia y terceros publicadas por el proyecto.
- [TUF — Client conformance results (actualizado 23-12-2026 02:00 UTC)](https://theupdateframework.github.io/tuf-conformance/) — pruebas publicadas para go-tuf, python-tuf, sigstore-java, sigstore-rust y tuf-js.
- [go-tuf/v2 API y módulos](https://pkg.go.dev/github.com/theupdateframework/go-tuf/v2) — cliente TUF Go y módulos de metadata/updater.
- [go-tuf v2 README](https://github.com/theupdateframework/go-tuf) — funciones, ejemplos, CLI de conformidad y licencia Apache-2.0.
- [go-tuf v2.6.0 Updater API](https://pkg.go.dev/github.com/theupdateframework/go-tuf/v2/metadata/updater) — refresco, resolución de targets, descarga, cancelación y seguridad de concurrencia.
- [sigstore-tuf 0.18.0](https://docs.rs/sigstore-tuf/latest/sigstore_tuf/) — cliente TUF Rust, estado implementado, almacenamiento offline y limitaciones de descarga.
- [sigstore-tuf Updater API](https://docs.rs/sigstore-tuf/latest/sigstore_tuf/client/struct.Updater.html) — flujo, caché y descarga de targets.
- [sigstore-rust repository](https://github.com/sigstore/sigstore-rust) — workspace Rust y módulos Sigstore/TUF.
- [GraalVM JDK 25 — JCA Security Services](https://www.graalvm.org/jdk25.6/reference-manual/native-image/dynamic-features/JCASecurityServices/) — consideraciones de JCA/reflection en Native Image.
- [Go cgo documentation](https://go.dev/src/cmd/cgo/doc.go) — control `CGO_ENABLED` y requisitos de compilación cruzada cuando cgo está habilitado.
- [Sigstore Java client](https://docs.sigstore.dev/language_clients/java/) — API, integración TUF y limitaciones offline.
- [sigstore-java repository](https://github.com/sigstore/sigstore-java) — módulos y API publicada.
- [Node.js release process](https://github.com/nodejs/node/blob/main/doc/contributing/releases.md) — SHASUMS256.txt y firma detached de releases.
- [Adoptium GPG verification](https://adoptium.net/installation/gpg-verification) — checksum y `signature_link` del API.
- [Apache release verification](https://www.apache.org/info/verification) — diferencia entre hash y autenticidad/firma.
- [Apache Maven downloads](https://maven.apache.org/download.cgi) — checksums SHA-512 y firmas PGP de distribución.
- [Gradle Wrapper](https://docs.gradle.org/current/userguide/gradle_wrapper.html) — checksum de distribución y Wrapper JAR.
- [Gradle — Securing the Build Tool](https://docs.gradle.org/current/userguide/securing_build_tool.html) — URLs/versiones fijadas y verificación de distribución.
- [mise registry](https://mise.jdx.dev/registry) — ejemplo de registro curado que informa qué controles de checksum, firma/provenance se aplican por backend/tool.
- [asdf plugin creation](https://asdf-vm.com/plugins/create.html) — modelo de plugins basados en scripts ejecutables; referencia para evitar ejecutar código arbitrario desde metadata en JWeb.

## 7.17. Evaluación de implementaciones TUF y lenguaje de la CLI — investigación del 23-12-2026 — Fase 2 (Post-MVP)

> **Estado:** evaluación técnica y recomendación provisional. No se ha aprobado el lenguaje de implementación de la CLI ni el cliente TUF. La conclusión debe validarse con un prototipo, pruebas de conformidad y mediciones de tamaño/recursos.

**Pregunta:** ¿conviene implementar la CLI en Java con `sigstore-java`, crear una CLI nativa en Go/Rust con un cliente TUF, o mantener una CLI Java y delegar TUF a un helper nativo?

### 7.17.1. Resultado actualizado de conformidad TUF

La página oficial de TUF indica una actualización el 23-12-2026 a las 02:00 UTC:

| Cliente | Aprobadas | Fallidas | Skipped | Xfailed | Pass rate |
|---|---:|---:|---:|---:|---:|
| `go-tuf` | 117 | 0 | 0 | 2 | 98 % |
| `sigstore-java` | 94 | 0 | 0 | 25 | 79 % |
| `sigstore-rust` | 119 | 0 | 0 | 0 | 100 % |
| `python-tuf` | 119 | 0 | 0 | 0 | 100 % |
| `tuf-js` | 119 | 0 | 0 | 0 | 100 % |

Los dos `xfailed` de `go-tuf` son las pruebas de RSA-PSS SHA-384 y SHA-512. Los 25 `xfailed` de `sigstore-java` abarcan, entre otros, metadata bytes matching, algoritmos RSA-PSS, nombres de roles inusuales, repositorios estáticos y búsqueda/recorrido de delegaciones. Los `xfailed` no son fallos de ejecución ni `skipped`; indican pruebas marcadas como expected failure. La suite es evidencia útil de compatibilidad, no una certificación de seguridad ni una demostración de mantenimiento, comportamiento de red, integración Native Image o descarga streaming.

**Advertencia de nomenclatura:** la fila `sigstore-rust` corresponde al cliente TUF de Sigstore implementado en Rust (`sigstore-tuf`); no debe confundirse con todos los crates Rust llamados `tuf`, ni con la lista general de implementaciones TUF.

### 7.17.2. Opción A — CLI Java + `sigstore-java` / Sigstore TUF integration

**Ventajas**

- Mantiene Java como lenguaje de la CLI y simplifica el modelo de contribución a nivel de lenguaje.
- `sigstore-java` es una biblioteca Java existente, requiere Java 11 o posterior y ofrece integración TUF para actualizar material de confianza de Sigstore.
- Evita introducir Go o Rust en el código de la CLI.
- Java 25/GraalVM Native Image podría distribuirse como ejecutable autónomo sin que el usuario final instale una JVM; FFM está soportado por defecto desde GraalVM 25, aunque FFM no es necesario para TUF en sí.

**Limitaciones y riesgos**

- La documentación de Sigstore Java describe principalmente un cliente de firma/verificación Sigstore y TUF para gestionar la raíz de confianza de Sigstore. La API estable declarada se centra en `KeylessSigner` y `KeylessVerifier`; no se ha demostrado una API pública estable de alto nivel para administrar un repositorio TUF arbitrario de toolchains.
- La conformidad TUF publicada es 79 % (94 aprobadas, 0 fallidas, 25 `xfailed` a 23-12-2026). Varios casos omitidos/esperados como fallo se relacionan con delegaciones y búsqueda de targets, que podrían ser relevantes si el catálogo crece o delega por proveedor/plataforma.
- La verificación offline por defecto no está habilitada porque el cliente consulta el repositorio TUF de Sigstore para actualizaciones de la raíz; la documentación ofrece configurar una raíz cacheada o personalizada, pero esto no equivale automáticamente a un cliente genérico con política offline para JWeb.
- Native Image requiere probar la configuración de JCA/servicios criptográficos y reflexión. GraalVM documenta que JCA utiliza un modelo de proveedores y puede requerir configuración/registro para Native Image.
- La CLI Java Native Image tendría una cadena de compilación nativa específica por plataforma. No se han medido tamaño final, RAM, arranque ni compatibilidad del conjunto de dependencias `sigstore-java` con Native Image.

**Evaluación:** opción coherente con la uniformidad Java, pero la biblioteca estudiada no cubre claramente el contrato de cliente TUF genérico requerido. No se debe implementar un cliente TUF propio para compensarlo. Solo reabrir esta opción si aparece una API Java generalista con conformidad suficiente o si el catálogo se limita deliberadamente a un caso verificable y no se necesitan delegaciones; aun así, debe pasar pruebas de seguridad y Native Image.

### 7.17.3. Opción B1 — CLI completa en Go + `go-tuf/v2`

**Evidencia disponible**

- `go-tuf/v2` es la implementación Go del proyecto The Update Framework. La versión 2.6.0 consultada está publicada bajo Apache-2.0 (27-11-2026) y el módulo v2 se presenta como sucesor de la implementación legacy de `go-tuf`, que está deprecada.
- Incluye API de metadata, estado `TrustedMetadata`, configuración/fetcher, Updater, delegaciones y cliente multi-repository TAP 4. El repositorio ofrece ejemplo de cliente y una CLI para el flujo de cliente TUF.
- La conformidad TUF publicada es 98 %: 117 aprobadas, 0 fallidas, 2 `xfailed` (RSA-PSS SHA-384 y SHA-512) al 23-12-2026.
- La API `Updater` carga una raíz local de confianza, refresca Root → Timestamp → Snapshot → Targets, resuelve target info y verifica descargas contra metadata firmada.
- La API `Updater` no es segura para uso concurrente; debe protegerse con sincronización externa o usarse una instancia por operación.
- `Refresh` se ejecuta una sola vez por vida de la instancia. Si una cancelación/interrupción deja el estado avanzado parcialmente, la documentación recomienda construir un Updater nuevo para reintentar.

**Limitación crítica para JWeb: descargas grandes**

`DownloadTarget`/`DownloadTargetContext` devuelve `[]byte`. El código v2.6.0 descarga a bytes, ejecuta `VerifyLengthHashes(data)` y escribe los bytes al archivo. Por tanto, el target completo se mantiene en memoria. Esto no es apropiado para artefactos como GraalVM (cientos de MB) bajo el presupuesto de RAM del instalador.

**Integración recomendada si se usa Go**

- Utilizar `go-tuf/v2` para autenticación/actualización de metadata y resolución del `TargetFiles` autorizado.
- No usar `DownloadTarget` para toolchains grandes.
- Implementar un descargador streaming separado que use el target ya autenticado: escribir a `.part`, calcular SHA-256 incrementalmente, controlar longitud, aplicar la política ya aprobada de ETag fuerte + If-Range, y solo aceptar el archivo si coincide exactamente con longitud/hash del target TUF.
- El cálculo incremental del hash del archivo no reimplementa TUF: aplica los hashes declarados por metadata que ya validó la biblioteca. El código deberá probarse exhaustivamente frente a los vectores de metadata y a interrupciones.
- Crear una instancia de Updater por transacción de refresh/selección o sincronizar su acceso; ante refresh parcial cancelado, crear una instancia nueva que lea el estado persistido y valide la cadena desde la raíz confiable.

**Ventajas operativas**

- Una sola CLI Go puede implementar `doctor`, `setup`, descarga, catálogo, locks, proceso hijo y coordinación de Maven/Gradle/Node sin helper adicional.
- El usuario final recibe un binario Go; no necesita instalar Go. El toolchain Go solo se necesita para contribuir/compilar la CLI y en CI.
- Es posible intentar builds sin cgo (`CGO_ENABLED=0`) para reducir dependencias de runtime y facilitar builds cruzados. No se afirma todavía que todos los targets vayan a ser estáticos/portables: debe verificarse la graph de dependencias, `file`/`ldd` y cada sistema objetivo.
- Go aporta contextos/cancelación y APIs de sistema/red adecuadas para una CLI de instalación.

**Costes**

- El proyecto incorpora un segundo lenguaje de implementación (Java runtime + Go CLI, además de TypeScript frontend). Hay que documentar límites entre subsistemas y mantener CI/lint/tests para Go.
- No se han medido el tamaño del binario Go, RSS, arranque ni tiempos frente a Java Native Image/Rust.
- El `go-tuf` updater requiere sincronización externa y ciclo de vida cuidadoso; su descarga incorporada no debe usarse para targets grandes.

**Evaluación:** la opción más directa para una CLI completa con cliente TUF generalista y mantenido bajo el proyecto TUF. La conformidad publicada es alta, aunque no total. Es una candidata fuerte para el prototipo, siempre que el descargador de artefactos sea streaming y no use `DownloadTarget`.

### 7.17.4. Opción B2 — CLI completa en Rust + `sigstore-tuf`

**Evidencia disponible**

- `sigstore-tuf` 0.18.0 es una implementación pura de Rust; la documentación la describe como un cliente TUF enfocado en las necesidades de Sigstore pero deliberadamente interoperable con repositorios del ecosistema, incluidos los creados por `tuf-on-ci`/`securesystemslib`.
- Implementa parsing de metadata, canonical JSON compatible con TUF, key IDs declarados, cadena de root, verificación de Timestamp/Snapshot/Targets, threshold de firmas, anti-rollback, expiración, delegaciones, límites de tamaño, transportes enchufables, HTTP y caché de metadata offline.
- `sigstore-rust` obtiene 100 % en la tabla de conformidad TUF publicada (119/119, 0 fallidas, 0 skipped, 0 xfailed) a 23-12-2026.
- Tiene una API `Updater` con `refresh`, `get_target_info`, delegaciones, `get_target`, `download_target` y almacenamiento persistente/verificación de caché.

**Limitación crítica para JWeb: descargas grandes**

La documentación de `Updater::download_target` dice expresamente que el target completo se guarda en un `Vec<u8>` antes de comprobar hash. Esto es intencional para targets pequeños de Sigstore y el propio documento recomienda implementar una variante streaming para descargas grandes. `get_target` también sigue esa ruta. Por tanto, no debe utilizarse directamente para GraalVM/Node/Gradle grandes.

**Integración posible**

- Utilizar `refresh` y `get_target_info` para obtener target metadata autenticada.
- Implementar un transport/descargador streaming y hash incremental, siguiendo longitud/hash declarados; aplicar Range/If-Range ya aprobado por JWeb.
- Reutilizar `TrustedMetadataSet`/`Updater` para la validación TUF; no reescribir canonical JSON, firmas, delegaciones ni root rotation.
- Evaluar la persistencia de `FileStore` y su política offline con un prototipo.

**Ventajas**

- Mejor resultado en la suite de conformidad consultada: 119/119.
- Biblioteca modular y pura de Rust; no requiere runtime Rust para usuarios finales cuando se distribuye como binario.
- La arquitectura documentada separa la máquina de estado confiable de transporte y almacenamiento, lo que facilita pruebas.
- Es una opción razonable si el proyecto quiere aceptar Rust en la capa de tooling o si el mantenedor ya domina ese ecosistema.

**Costes y riesgos**

- `sigstore-tuf` es 0.18.0 (pre-1.0), y su alcance explícito está centrado en Sigstore; hay que evaluar estabilidad de API, política de releases y mantenimiento antes de depender de él para el catálogo principal.
- La suite TUF 119/119 no demuestra que el crate esté diseñado y optimizado para descargar archivos binarios grandes; la limitación `Vec<u8>` está documentada.
- La cadena de compilación Rust puede requerir targets, toolchains y, según dependencias/features/plataforma, herramientas nativas adicionales. No se ha medido frente a Go.
- Añade Rust como segundo lenguaje de tooling y aumenta las necesidades de CI/contribución. La librería declara AWS-LC/rustls en el proyecto Sigstore; debe auditarse qué componentes se arrastran al seleccionar solo `sigstore-tuf`.

**Evaluación:** candidato técnicamente fuerte por conformidad y arquitectura, pero con más cautela por especialización en Sigstore, versión pre-1.0 y la necesidad de implementar un camino streaming externo. Debe mantenerse como alternativa real a Go para el prototipo, no descartarse por la falta de familiaridad del usuario.

### 7.17.5. Opción C — CLI Java + helper nativo Go/Rust

**Modelo:** la CLI Java gestiona comandos y experiencia del usuario; un ejecutable Go/Rust se invoca para tareas TUF.

**Ventajas**

- Mantiene la mayor parte de la CLI en Java.
- Permite reutilizar `go-tuf/v2` o `sigstore-tuf` sin reimplementar TUF.
- El usuario final no necesita instalar Go/Rust si el helper está incluido en la distribución.

**Costes**

- Se distribuyen y versionan al menos dos ejecutables nativos por plataforma; aumentan tamaño, firmas, inventario SBOM, matriz de release y actualizaciones.
- Hay que definir un protocolo IPC estable, versionado y seguro (stdin/stdout estructurado, errores por stderr, límites de mensajes, rutas normalizadas, cancelación, timeouts y control de procesos). Nunca interpolar shell.
- La CLI debe coordinar dos ciclos de vida, detectar helper ausente/corrupto/incompatible y mantener atomicidad entre estados.
- Si el helper descarga el target, debe resolver el streaming; si solo devuelve metadata, la CLI Java tendrá que implementar el descargador/hash streaming de forma idéntica.
- Si la CLI Java se compila con Native Image, se mantiene el trabajo de GraalVM, JCA/Native Image y builds por plataforma, además de construir el helper. Si se ejecuta en JVM, se contradice la meta de CLI autónoma ligera.
- Una integración FFM/JNI in-process en lugar de IPC no elimina el coste de builds nativos ni el acoplamiento ABI; aumenta la complejidad de distribución y debugging.

**Evaluación:** la opción menos atractiva salvo que exista un requisito firme de mantener Java como único lenguaje de la CLI. El helper no debe añadirse solo para encapsular TUF si toda la CLI puede implementarse en el mismo lenguaje que el cliente TUF.

### 7.17.6. Comparación consolidada

| Criterio | Java + Sigstore Java | CLI Go + go-tuf/v2 | CLI Rust + sigstore-tuf | Java CLI + helper |
|---|---|---|---|---|
| Cliente TUF genérico | No demostrado por API estable de Sigstore Java | Sí, API Updater | Sí, API Updater, aunque enfocado a Sigstore | Depende del helper |
| Conformidad publicada | 79 % | 98 % | 100 % | La del helper |
| Descarga target nativa streaming | No demostrado como API estable genérica | No; devuelve `[]byte` | No; devuelve `Vec<u8>` | Requiere implementación propia o streaming del helper |
| Necesita descargador streaming JWeb | Sí para archivos grandes | Sí | Sí | Sí |
| Ejecutable autónomo para usuario | Posible con Native Image, validar JCA | Sí, binario Go | Sí, binario Rust | Dos binarios |
| Lenguajes en tooling | Java | Go | Rust | Java + Go/Rust |
| Toolchain del contribuidor | JDK/GraalVM | Go | Rust/Cargo | JDK/GraalVM + Go/Rust |
| Riesgo de integración | TUF genérico/API y Native Image | Ciclo de Updater, concurrencia, streaming | Pre-1.0/especialización, streaming | IPC, doble release y doble runtime/build |
| Complejidad de release | Binario Java AOT por plataforma | Binario Go por plataforma | Binario Rust por plataforma | Java AOT + helper por plataforma |

Los tamaños finales de binarios, RAM/CPU y tiempos no han sido medidos; la tabla no implica que Go o Rust produzcan necesariamente binarios menores que Java Native Image.

### 7.17.7. Recomendación provisional

**Candidato principal para prototipo: una CLI completa en Go con `go-tuf/v2`, sin helper separado.** Razones:

1. `go-tuf/v2` ofrece un cliente TUF genérico con APIs de actualización, delegaciones y repositorios múltiples, y 98 % de conformidad con 0 tests fallidos en la fotografía consultada.
2. La CLI puede contener tanto TUF como el gestor de descarga/instalación, evitando IPC y doble distribución.
3. El usuario final solo instala un binario; Go no sería una dependencia runtime ni una herramienta que los usuarios de aplicaciones Java necesiten instalar.
4. El build sin cgo es una hipótesis atractiva para binarios autónomos, pero debe verificarse en todos los targets.
5. La limitación de descarga en memoria se resuelve separando `GetTargetInfo` (metadata TUF confiable) del downloader streaming JWeb; no se debe llamar `DownloadTarget` para artefactos grandes.

**Alternativa de prototipo que debe compararse: CLI Rust con `sigstore-tuf`.** El 100 % de conformidad y la arquitectura modular son argumentos reales; sus contrapesos son versión pre-1.0, foco Sigstore y descarga `Vec<u8>`. No se debe tomar el resultado de conformidad como ganador automático.

**No recomendar por ahora:** CLI Java basada en `sigstore-java` para un repositorio TUF genérico, ni Java CLI + helper, salvo que nuevos datos cambien la evaluación.

Esta recomendación es provisional y no constituye aprobación del lenguaje. El framework de escritorio y runtime de aplicaciones sigue siendo Java; elegir Go/Rust solo para tooling no modifica esa decisión.

### 7.17.8. Requisito de bootstrap: confiar en la primera CLI

TUF dentro de la CLI protege catálogo y toolchains una vez que se ejecuta una CLI auténtica, pero no resuelve por sí solo cómo confiar en la primera descarga de esa CLI. El instalador Bash no puede descargar el binario y confiar en un hash publicado junto al mismo binario desde el mismo origen sin una raíz previa.

Antes de implementar el instalador hay que elegir una raíz de confianza de bootstrap, por ejemplo:

- firma del artefacto verificada por una clave pública/fingerprint incorporada en el bootstrapper;
- paquete distribuido por un canal de paquetes que ya autentique la publicación;
- bootstrapper binario pequeño que incorpore la raíz TUF y la verificación;
- mecanismo de firma de plataforma con claves y proceso de rotación definidos.

No se ha elegido una alternativa. El script no debe usar `curl | sh` sin verificación ni tratar un checksum descargado del mismo origen como autenticación independiente. Deben definirse la rotación de la clave inicial, recuperación si la clave se compromete y actualización del bootstrapper.

### 7.17.9. Plan de prototipo comparativo

Construir dos prototipos pequeños, no dos CLIs completas:

**Prototipo Go:**
- `go-tuf/v2` fijado a una versión/tag revisado.
- Root embebido y un repositorio TUF de prueba.
- Refresh de metadata, resolución de target y delegación de prueba.
- Descargador streaming propio que aplica longitud/hash firmados, ETag fuerte + If-Range y `.part`.
- Prueba de cancelación de refresh y recreación del Updater.
- `CGO_ENABLED=0` cuando el grafo lo permita.

**Prototipo Rust:**
- `sigstore-tuf` fijado a versión exacta.
- Las mismas fixtures/repositorio de prueba.
- Refresh, target info, delegación y persistencia offline.
- Descargador streaming externo a `Updater::download_target`.
- Builds de la matriz objetivo y evaluación de dependencias transitivas.

**Medir en ambos:** tamaño comprimido y extraído, dependencias dinámicas, RAM en refresh, RAM durante target de 300 MB (o tamaño representativo), CPU, arranque, complejidad de build por OS/arch, tests de conformidad e interrupción/reanudación. Comparar contra un Java Native Image mínimo solo si la ruta Java demuestra primero una API TUF genérica utilizable.

No se fijan umbrales hasta ejecutar las pruebas en el hardware objetivo. La selección final debe ponderar la facilidad de mantenimiento comunitario, seguridad y release multiplataforma, no solo porcentaje de conformidad.

### 7.17.10. Decisiones pendientes

1. Aprobar o no Go como lenguaje de la CLI; actualmente solo es recomendación provisional.
2. Decidir si se implementa y compara Rust como alternativa antes de cerrar.
3. Fijar versiones concretas de `go-tuf/v2` o `sigstore-tuf` después de revisar releases y avisos de seguridad.
4. Definir el descargador streaming que conecta la metadata TUF a la política ETag fuerte + If-Range aprobada en 7.15.
5. Determinar si el catálogo requerirá delegaciones desde MVP; aunque no se utilicen inicialmente, no se deben invalidar sin justificación las capacidades del cliente elegido.
6. Definir el modelo de concurrencia y recreación de clientes TUF tras cancelación parcial.
7. Elegir el mecanismo de bootstrap seguro de la primera CLI y rotación de su clave raíz.
8. Medir tamaño, RAM, CPU, arranque y matriz de builds.
9. Definir el plan de pruebas de conformidad y compatibilidad de metadata de repositorios externos.

### 7.17.11. Fuentes

- [TUF Client Conformance Results — snapshot 23-12-2026 02:00 UTC](https://theupdateframework.github.io/tuf-conformance/) — pass/fail/skipped/xfail para clientes TUF.
- [go-tuf/v2 repository](https://github.com/theupdateframework/go-tuf) — implementation, API, ejemplos y CLI de conformidad; Apache-2.0.
- [go-tuf/v2 module](https://pkg.go.dev/github.com/theupdateframework/go-tuf/v2) — versión y paquetes.
- [go-tuf/v2 updater package v2.6.0](https://pkg.go.dev/github.com/theupdateframework/go-tuf/v2/metadata/updater) — firmas, refresh, target lookup, cancelación, concurrencia y descarga a `[]byte`.
- [go-tuf v2.6.0 updater source](https://github.com/theupdateframework/go-tuf/blob/v2.6.0/metadata/updater/updater.go) — comprobación de buffering de `DownloadTarget` y verificación `VerifyLengthHashes`.
- [sigstore-rust repository](https://github.com/sigstore/sigstore-rust) — workspace y crate `sigstore-tuf`.
- [sigstore-tuf 0.18.0 documentation](https://docs.rs/sigstore-tuf/latest/sigstore_tuf/) — implementación, status, cache/offline, delegations y limitaciones.
- [sigstore-tuf Updater API](https://docs.rs/sigstore-tuf/latest/sigstore_tuf/client/struct.Updater.html) — `refresh`, `get_target_info`, `get_target` y `download_target`.
- [Sigstore Java client](https://docs.sigstore.dev/language_clients/java/) — API estable y limitaciones offline.
- [GraalVM JDK 25 — JCA Security Services](https://www.graalvm.org/jdk25.6/reference-manual/native-image/dynamic-features/JCASecurityServices/) — proveedores JCA y configuración en Native Image.
- [GraalVM JDK 25 — FFM in Native Image](https://www.graalvm.org/jdk25/reference-manual/native-image/native-code-interoperability/ffm-api/) — FFM disponible por defecto desde GraalVM 25; no implica que TUF lo necesite.
- [Go cgo documentation](https://go.dev/src/cmd/cgo/doc.go) — comportamiento de cgo y necesidades para cross-compilation.

### 7.17.12. Nota de auditoría del entorno (23-12-2026)

> Observaciones de la Etapa 1 de la comparativa Go/Rust. No aprueban lenguaje, biblioteca TUF, catálogo ni arquitectura.

- **Entorno auditado:** NixOS 26.05, Linux 6.18.57, x86_64, glibc 2.42, AMD Ryzen 5 7235HS (8 hilos), 15 GiB de RAM. Go, Rust y Cargo no están en el PATH; el nixpkgs local ofrece Go 1.26.8, `go_1_27` 1.27.2 y rustc/cargo 1.95.0.
- **Requisito de Go:** el `go.mod` de `go-tuf/v2` v2.6.0 declara `go 1.27`.
- **Dependencia criptográfica en Rust:** `sigstore-tuf` 0.18.0 activa por defecto la feature `aws-lc-rs`, que incluye código C. Esto matiza la descripción «pura de Rust» de 7.17.4; falta medir su efecto en compilación y distribución.

### 7.17.13. Etapa 2: lectura de código y revisión de dependencias (23-12-2026)

> Resultados de leer el código publicado de `go-tuf/v2` 2.6.0 y `sigstore-tuf` 0.18.0 y de consultar registros de paquetes, GitHub y OSV. No se ha ejecutado ninguna biblioteca. No aprueban lenguaje, biblioteca TUF, catálogo ni arquitectura.

**Camino para streaming sin modificar las bibliotecas:** ambas entregan longitud y hashes autenticados (`GetTargetInfoContext` en Go, `get_target_info` en Rust). La URL del target debe construirse por cuenta propia: con `consistent_snapshot`, `dir/<hash>.nombre`, prefiriendo SHA-256.

**Diferencias observadas en el código:**

| Comportamiento | Go | Rust |
|---|---|---|
| Algoritmo de hash desconocido | Rechaza | Lo ignora si hay otro válido |
| Rol delegado ausente en snapshot | Error | Lo omite y continúa |
| 403 al buscar el siguiente root | Error | Lo trata como 404 |
| Rotaciones de root por defecto | 256 | 32 |
| Fallo al escribir la caché de metadata | Devuelve error | Solo avisa |

**Dependencias y avisos (análisis estático, no sustituye a `go list` ni `cargo tree`):**

- Go: 13 módulos contando `go-tuf`; licencias Apache-2.0, MIT y BSD.
- Rust: cota superior de 204 crates; licencias permisivas, con expresión compuesta en `aws-lc-sys`.
- OSV lista 8 avisos para la biblioteca estándar de Go 1.27.2 y ninguno para 1.27.5.
- `serde_json` 1.0.154, fijado en el lockfile del crate, tiene tres avisos; se necesita 1.0.157 o superior.

**Requisitos comunes propuestos para los prototipos — PROPUESTA:**

- Cliente HTTP propio con timeouts de conexión e inactividad. El fetcher de Go no define timeouts; el de Rust fija 120 s que, según la semántica de `reqwest`, abarcan la petición completa (POR VALIDAR).
- `Accept-Encoding: identity`, SHA-256 obligatorio y validación de la ruta del target.
- Recalcular el hash del `.part` al reanudar.
- Volver a comprobar la expiración antes de aceptar el artefacto. En Go la hora de referencia se fija al crear el `Updater`.

### 7.17.14. Parámetros experimentales de la PoC (23-12-2026)

> Aprobados por el usuario exclusivamente para la prueba de concepto Go/Rust. No son decisiones definitivas del framework ni eligen lenguaje, biblioteca TUF, catálogo o arquitectura.

- Rechazar algoritmos de hash desconocidos en ambos prototipos.
- Mantener los límites predeterminados de cada biblioteca y documentar sus diferencias.
- Utilizar `aws-lc-rs` en Rust.
- Excluir `tuf-conformance` de esta primera comparación.
- No activar si la revalidación falla por falta de red; conservar el `.part` cuando 7.15 lo permita.
- Considerar que es la misma autorización cuando coinciden ruta, longitud y hashes, la metadata original sigue vigente y la nueva autorización valida el mismo contenido.
- Registrar las identidades inicial y final de la metadata, sin exigir versiones idénticas.
- Timeout total de 120 segundos por operación de refresh.
- **Umbral experimental:** diferencia máxima de 32 MiB de RSS entre los artefactos de 30 MiB y 1 GiB. No es un requisito del producto.

La política de reanudación de 7.15 no se modifica.

### 7.17.15. Cierre de la Etapa 4 de la PoC (23-12-2026)

> Resultados experimentales de `prototypes/tuf-compare/`. No son conclusiones definitivas de seguridad, no eligen biblioteca ni lenguaje y no son decisiones del framework. No se han ejecutado benchmarks.

**Resultado:** ambos prototipos compilan y cada uno supera 59 pruebas funcionales en tres pasadas consecutivas. Tres de esas pruebas son de caracterización: registran la conducta sin aprobarla ni suspenderla.

**Conductas observadas:**

| Escenario | Go (`go-tuf/v2` 2.6.0) | Rust (`sigstore-tuf` 0.18.0) |
|---|---|---|
| Rotaciones de root sin error | 1 a 256 en una ejecución | 1 y 31 en una ejecución |
| 32 o 33 roots nuevos | Sin error | Error en la primera ejecución; la segunda llega al último |
| 256 roots nuevos | Sin error | Error en las dos ejecuciones |
| 257 roots nuevos | La primera ejecución se queda en la rotación 256 sin error; la segunda llega al último | Error en las dos ejecuciones |
| HTTP 403 al buscar el siguiente root | Error | Lo trata como fin de la cadena y continúa |
| Rol delegado ausente en snapshot | Error | Omite el rol y resuelve el target en el siguiente |

El valor del límite (256 en Go, 32 en Rust) es configuración; la conducta al alcanzarlo es de la biblioteca.

**Raíz almacenada:**

- Go: el prototipo entrega a `go-tuf` el `root.json` guardado como raíz local de confianza y la biblioteca confía en él.
- Rust: `sigstore-tuf` vuelve a verificar la cadena desde la raíz fijada.

Sus implicaciones para la confianza están POR VALIDAR.

**Sin probar:** timeouts de conexión, inactividad y refresh; SIGTERM; HTTPS y proxy; `multipart`; respuesta 206 con ETag distinto; `Content-Encoding`; expiración de root y de roles delegados durante la descarga; caché de metadata corrupta. Los redirects solo se han probado como rechazo.

**Revisión:** el código y las pruebas tienen el mismo autor (IA) y todavía no han recibido revisión independiente.

**Portabilidad:** el binario de Go es estático; el de Rust enlaza dinámicamente con la glibc de `/nix/store` y no es portable tal como está.

### 7.17.16. Etapa 5, bloque B: seguridad y recuperación (23-12-2026)

> Resultados experimentales. No eligen lenguaje ni biblioteca y no son decisiones del framework. Detalle en `prototypes/tuf-compare/results/block-b/INFORME.md`.

**HECHOS (pruebas automatizadas, dos ejecuciones coincidentes):** de 72 pruebas del bloque (64 y 8 de plazos), Go falla 6 y Rust 1. La batería base de 59 sigue pasando en ambos. Los prototipos no se modificaron.

**Defectos reproducidos, sin corregir:**

| Defecto | Afecta | Origen |
|---|---|---|
| Sustituir el `root.json` guardado permite activar contenido de un repositorio hostil | Go | Integración |
| Tras un refresh interrumpido se acepta un rollback de targets (exige claves de timestamp y snapshot) | Rust | Biblioteca |
| Un `root.json` corrupto exige borrado manual | Go | Integración |
| Un error de disco se informa como error de red | Go | Integración |
| Un symlink en `partial/` hace escribir fuera del directorio de estado | Go y Rust | Integración |

**Modelo de atacante:** si solo puede modificar la metadata en caché, las firmas protegen en Rust el contenido frente a claves ajenas; en Go no, por el primer defecto. En ambos puede borrar la caché y quitar el piso anti-rollback. Si además puede modificar `store/` y `active`, ningún prototipo garantiza `active`: queda fuera del modelo.

**Plazos:** 10 s de conexión en descarga, 30 s de inactividad y 120 s de refresh se cumplen en ambos. Difieren ante una respuesta de metadata detenida (Go 120 s; Rust 60 s). La descarga total y la espera del lock no tienen límite.

**Pendiente de decisión:** correcciones; si `metadata` puede seguir redirects (hoy ambos los siguen); precedencia entre la raíz fijada y la guardada.

**Revisión independiente:** otro agente de IA, solo lectura; no es una auditoría externa. Sus hallazgos están aparte, en `results/block-b/REVISION-AGENTE.md`; varios no se han reproducido.

### 7.17.17. Correcciones de los defectos 1, 3, 4 y 5 (23-12-2026)

> Prototipos experimentales. Actualiza el estado de los defectos de 7.17.16, que se conserva como registro. Detalle en `prototypes/tuf-compare/results/fixes/INFORME.md`.

| Defecto | Estado (HECHOS probados) |
|---|---|
| 1. Raíz guardada sustituida (Go) | Corregido: el ancla es la raíz fijada; la caché solo cuenta si encadena desde ella |
| 2. Rollback tras refresh interrumpido (Rust) | **Sin corregir.** Limitación de `sigstore-tuf` 0.18.0, la última publicada a 23-12-2026 |
| 3. Symlink en `.part` (ambos) | Corregido para symlinks. **Abierto:** con enlaces duros, la reanudación sigue pudiendo escribir fuera del estado |
| 4. `root.json` corrupto (Go) | Corregido: se recupera desde la raíz fijada y la historia verificada |
| 5. Disco informado como red (Go) | Corregido en los casos probados; estado activo y parcial conservados |

**Validación:** batería base 59 de 59 en ambos; bloque B, Go 64 de 64 y Rust 63 de 64 (defecto 2); plazos 8 de 8; pruebas de propiedades 28 de 28, incluida una que solo registra la carrera abierta. Sin revisión independiente de estos cambios.

**PROPUESTA (defecto 2, sin decidir):** `results/fixes/PROPUESTA-DEFECTO-2.md` compara almacén transaccional, piso propio de versiones, copia verificada del último snapshot, parche local, corrección en origen y documentar la limitación.

**PENDIENTE DE DECISIÓN:** alternativa para el defecto 2; tratamiento de la carrera con enlaces duros; portabilidad fuera de Linux x86_64 de la protección añadida.

### 7.17.18. Cierre de la comparativa (23-12-2026)

**DECISIÓN APROBADA** ([ADR 0001](docs/adr/0001-close-tuf-poc-and-prioritize-core-mvp.md)): Go (`go-tuf/v2` 2.6.0) queda seleccionado **provisionalmente** para el gestor de toolchains de Fase 2. La ruta de Rust (`sigstore-tuf`) se archiva. Los pendientes de 7.17.15 a 7.17.17 sobre la PoC quedan así:

- Bloques A y C: no se ejecutan.
- Defecto 2: no se implementa ninguna mitigación; la propuesta queda archivada.
- Enlaces duros al reanudar: fuera del modelo de amenaza de esta etapa; el comportamiento sigue sin corregir.

**POR VALIDAR en Fase 2:** la portabilidad del binario de Go fuera de Nix (solo se comprobó que es estático) y la protección de `partial/` fuera de Linux (usa `/proc`).

---

# 8. Distribución de las aplicaciones finales

No confundir el instalador de la CLI con el empaquetado de aplicaciones creadas por el framework.

## 8.1. Objetivo

El usuario final de una aplicación no debería necesitar:

- Node.js;
- npm/pnpm;
- JDK/GraalVM;
- Maven/Gradle.

La aplicación empaquetada debe contener el ejecutable nativo y los assets web necesarios.

## 8.2. Dependencias de WebView

- Windows: WebView2 Runtime, idealmente Evergreen.
- Linux: bibliotecas WebKitGTK/GTK del sistema, declaradas correctamente por los paquetes.
- macOS: WKWebView del sistema.

No incluir Chromium completo como solución predeterminada, porque va contra el objetivo de tamaño y recursos.

## 8.3. Formatos potenciales

| SO | Formatos a evaluar |
|---|---|
| Windows | EXE, MSI |
| Linux | AppImage, DEB, RPM; Flatpak como formato posterior |
| macOS | APP, DMG, PKG |

No todos son alcance del MVP. Primero generar un ejecutable nativo funcional y reproducible por plataforma.

## 8.4. Build multiplataforma

No prometer cross-compilation universal. Native Image requiere builds específicos por OS/arquitectura y toolchain correspondiente.

**PROPUESTA posterior:** generar workflows CI con runners nativos de Windows, Linux y macOS para compilar cada target.

---

# 9. Seguridad y cadena de suministro

Requisitos de diseño propuestos:

- Bridge con registro explícito de comandos; no exponer todos los métodos Java automáticamente.
- Permisos denegados por defecto.
- Separación entre contenido local privilegiado y páginas externas.
- Validación de origen antes de permitir invocaciones privilegiadas.
- Scopes para filesystem y otras APIs.
- Evitar concatenar scripts con datos no confiables.
- Manejo seguro de rutas y MIME types en el asset loader.
- CSP y políticas para recursos externos cuando aplique.
- Verificación de checksum y firma de binarios descargados por el instalador.
- Versiones fijadas para toolchains y dependencias críticas.
- No ejecutar scripts remotos sin verificación.
- No ejecutar instalaciones del sistema con privilegios administrativos sin consentimiento.

La seguridad debe diseñarse junto con el bridge y el protocolo de assets, no añadirse al final.

---

# 10. Proyectos y tecnologías de referencia

Estos proyectos resuelven partes diferentes del problema. Ninguno debe describirse como una implementación idéntica a la propuesta.

| Proyecto | Qué estudiar | Diferencia o límite frente al objetivo |
|---|---|---|
| [Tauri 2](https://v2.tauri.app/concept/architecture/) | Arquitectura WebView, IPC, permisos/capabilities, CLI, plugin model. | Backend Rust; no es Java. Referencia principal de experiencia y modelo. |
| [Wails](https://wails.io/) | Backend Go, bindings, ventanas, eventos, CLI y build. | Especializado en Go. |
| [Neutralinojs](https://neutralino.js.org/docs/) | Núcleo pequeño, WebSocket, extensiones en otros lenguajes. | Usa un servidor estático local y WebSocket; extensiones en procesos externos. |
| [Avaje Webview](https://github.com/avaje/avaje-webview) | Java 25 FFM, wrappers de WebView, bindings, integración nativa. | Biblioteca de WebView; no entrega por sí sola la experiencia completa del framework propuesto. |
| [JCEF](https://github.com/chromiumembedded/java-cef) | Alternativa Java + Chromium. | No satisface el objetivo de evitar Chromium embebido como opción predeterminada. |
| [JavaFX WebView](https://openjfx.io/javadoc/25/javafx.web/javafx/scene/web/WebView.html) | Alternativa WebKit integrada en JavaFX. | Mayor acoplamiento al toolkit JavaFX; evaluar compatibilidad web. |
| [Electron](https://www.electronjs.org/) | Madurez del ecosistema, APIs, distribución, DX. | Chromium + Node embebidos; su perfil de recursos es distinto. |

## 10.1. Conclusión de la investigación existente

La oportunidad no consiste en crear otro motor web ni en reimplementar FFM. La propuesta es unificar componentes existentes en una experiencia Java desktop con:

- lifecycle;
- bridge tipado;
- code generation;
- permisos;
- CLI;
- gestión de toolchains;
- build y empaquetado;
- documentación y pruebas reproducibles.

Avaje Webview es el candidato inicial para experimentar, no una selección irrevocable.

---

# 11. MVP recomendado

El MVP debe demostrar una aplicación real mínima, no acumular APIs.

## 11.1. Vertical slice inicial

1. Crear una aplicación React + Vite + TypeScript.
2. Compilarla a assets estáticos.
3. Abrir esos assets en Avaje Webview.
4. Registrar una función Java accesible desde JavaScript.
5. Invocarla desde React mediante una promesa.
6. Recibir un resultado y gestionar un error.
7. Ejecutar la aplicación en JVM durante desarrollo.
8. Compilar el backend a Native Image.
9. Ejecutar el resultado sin JVM externa.
10. Medir recursos y comparar con Tauri bajo las mismas condiciones.

No implementar antes de ese resultado el sistema completo de plugins, filesystem API, tray, updater o CI generator.

## 11.2. Plataforma inicial

**PROPUESTA:** iniciar la prueba en Linux, por ser un entorno controlable para el responsable del proyecto y porque permite descubrir pronto los problemas de dependencias WebKitGTK.

Esto no significa que Linux sea la única plataforma objetivo. Windows y macOS deben entrar en la matriz de compatibilidad antes de llamar al proyecto multiplataforma.

## 11.3. Benchmark obligatorio

Comparar la misma aplicación y carga en:

- Tauri 2;
- Java + Avaje Webview en JVM;
- Java + Avaje Webview compilado con Native Image;
- Electron como referencia de ecosistema/recursos.

Medir:

- memoria en reposo;
- memoria tras cargar la UI;
- pico de memoria bajo carga;
- RSS y, en Linux, PSS del conjunto de procesos;
- CPU en reposo y durante operaciones;
- tiempo de arranque hasta UI utilizable;
- tiempo de primera renderización;
- tamaño de descarga/instalación;
- latencia de invocación JavaScript ↔ Java;
- estabilidad en sesiones prolongadas.

Incluir versiones, sistema operativo, hardware, flags de build, número de repeticiones y metodología. No comparar solo el proceso principal cuando WebView crea procesos auxiliares.

**No hay umbral de memoria aprobado todavía.** El objetivo es decidirlo después de obtener una línea base reproducible de Tauri y del prototipo.

---

# 12. Riesgos y cuestiones sin resolver

Los siguientes puntos no deben tratarse como resueltos.

## 12.1. Riesgos técnicos

- Compatibilidad real de Avaje Webview con Native Image en los tres sistemas.
- Carga de assets estáticos con origen seguro sin servidor HTTP local (probada solo en Linux, 3.8).
- API de FFM y gestión del ciclo de vida nativo.
- Hilos/event loop: Avaje documenta restricciones de creación de la primera ventana en macOS y Linux.
- Diferencias de WebView y Web APIs entre plataformas.
- Memoria total del WebView, no solo del backend Java.
- Compatibilidad de bibliotecas Java de terceros con Native Image.
- Toolchains nativas por OS/arquitectura.
- Distribución de dependencias WebView para usuario final.
- Compatibilidad de Oracle GraalVM 25 para macOS Intel; la documentación consultada indica AArch64.
- NixOS y bibliotecas dinámicas del WebView.

Para Linux x86_64 hay evidencia parcial en 3.8 (Native Image, memoria, hilos y enlazado); no cierra estos riesgos.

## 12.2. Decisiones pendientes

1. Nombre definitivo de la CLI (el del proyecto es Erid, ADR 0001).
2. Licencia: **DECIDIDA (23-12-2026): Apache-2.0** (`LICENSE`).
3. Adoptar Avaje Webview, contribuir a él, crear un fork o implementar otro adaptador.
   - **PROPUESTO, sin aceptar** ([ADR 0002](docs/adr/0002-avaje-webview-adoption-and-upstream-strategy.md)).
4. Sistema de build del propio repositorio: Maven o Gradle.
   - **DECIDIDO para el vertical slice (23-12-2026):** Maven. Para el resto del repositorio y para el soporte a Gradle sigue pendiente.
5. Si Maven y Gradle serán ambos targets del primer release o se priorizará uno y se añadirá el otro después.
6. Contrato de frontend: Vite primero; definir luego el contrato genérico de assets y dev server.
7. Política exacta de versiones de Node, pnpm, GraalVM y JDK.
8. Distribución GraalVM/OpenJDK que se administrará y sus términos de licencia.
9. Esquema/configuración del bridge y del serializador.
10. Protocolo seguro para assets locales.
    - **Evidencia (23-12-2026):** `erid://localhost` funciona en Linux (3.8). El protocolo para macOS y Windows sigue pendiente.
11. Matriz oficial de sistemas y arquitecturas.
12. Umbrales cuantitativos de rendimiento.
13. Formatos de empaquetado que entrarán en 0.1/1.0.
14. Política de actualización de CLI y toolchains.
15. Compatibilidad y firma de instaladores.
16. Estrategia para Mac Intel y Windows ARM64.
17. Cliente TUF/verificador del catálogo de toolchains, raíz inicial, custodia/rotación y umbrales de claves.
18. Esquema del catálogo, `jweb.lock`, canales, revocaciones, caducidad y modo offline (ver 7.16).

## 12.3. Riesgo de alcance

El mayor riesgo de planificación es construir una CLI, gestor de toolchains, generador de código, plugins, permisos, tres WebViews, empaquetadores y documentación antes de validar el camino Java Native Image + WebView.

Mitigación: prototipo vertical primero; cada capa se incorpora únicamente cuando el resultado anterior funciona.


## 12.4. Riesgo de tamaño y consumo del instalador

- Una CLI pequeña no garantiza una instalación pequeña: toolchains, cachés, wrappers y dependencias pueden ocupar mucho más que el bootstrapper.
- La descarga completa de GraalVM puede ser innecesaria para quien solo quiere instalar la CLI o trabajar en modo desarrollo.
- Native Image puede consumir gran cantidad de RAM/CPU durante la compilación; no confundir ese consumo puntual con el consumo de la CLI o de la aplicación empaquetada.
- La caché compartida puede ahorrar descargas, pero crecer sin control si no hay política de limpieza.
- Descargar herramientas automáticamente puede sorprender al usuario por el volumen de datos y espacio temporal.

**Mitigación propuesta:** instalación CLI-only, toolchains bajo demanda, estimación previa de descargas/espacio, reutilización de instalaciones compatibles, caché compartida con limpieza explícita y medición por perfil.

**Pendiente bloqueante:** aprobar presupuestos cuantitativos de tamaño/espacio/RAM/CPU/tiempo antes de implementar el instalador y el toolchain manager.

- Una cancelación o caída durante descarga/extracción puede dejar parciales; no deben confundirse con toolchains instaladas.
- Una promoción que no se gestione como commit puede activar una versión incompleta o dejar referencias incoherentes.
- Los procesos hijos de Maven/Gradle/Node/Native Image pueden sobrevivir a la CLI si no se gestionan como grupo.
- Reanudar descargas sin comprobar ETag/If-Range puede mezclar bytes de versiones distintas.
- Archivos comprimidos pueden contener rutas Zip Slip o enlaces que escapen el staging.
- Dos procesos de CLI pueden competir por la misma toolchain si no hay locks.
- La atomicidad de rename y la durabilidad ante pérdida de energía son garantías distintas y específicas de plataforma/filesystem.

**Mitigación propuesta:** journal por operación, staging aislado, artefactos verificados, toolchains inmutables, promoción final, recuperación idempotente, locks del SO, extracción segura y pruebas de fault injection. Ver sección 7.14.

---

# 13. Criterios de aceptación iniciales propuestos

Estos criterios son candidatos; necesitan revisión y aprobación antes de convertirse en requisitos formales.

Según el ADR 0001, para la v0.1 solo cuentan los apartados marcados «v0.1»; lo marcado «Fase 2» no la bloquea.

### Instalación y DX — Fase 2 (Post-MVP)

- La CLI puede instalarse sin un JDK previo.
- `doctor` diagnostica el entorno sin modificarlo.
- `setup` descarga solo herramientas necesarias y reutiliza instalaciones compatibles.
- La instalación por defecto no exige IDEs.
- Desarrollo no exige el toolchain de Native Image cuando no sea necesario.
- Maven/Gradle se ejecutan mediante wrappers.
- npm/pnpm se ejecutan según la configuración del proyecto.
- La instalación CLI-only no descarga toolchains grandes automáticamente.
- Antes de descargas grandes, la CLI informa tamaño estimado y espacio requerido cuando esos datos estén disponibles.
- La estimación separa descarga comprimida, espacio extraído, pico temporal, caché retenida y dependencias de sistema; si faltan metadatos, lo declara sin inventar cifras.
- La CLI no mantiene un proceso residente permanente como requisito del MVP.
- La limpieza de toolchains/cachés muestra el alcance y no elimina versiones usadas por proyectos.
- Se miden descarga, espacio instalado, espacio temporal, RAM, CPU y tiempo de cada perfil; los umbrales numéricos deben aprobarse antes de implementar el instalador.
- Las instalaciones/actualizaciones de toolchains usan staging, verificación y promoción posterior; fallos por falta de espacio no pueden dejar activa una versión incompleta.
- `jweb clean` no elimina cachés/repositorios gestionados por npm, pnpm, Maven o Gradle. La limpieza de cachés JWeb debe distinguir elementos referenciados de no referenciados.
- `package` permite controlar o limitar el consumo de recursos de Native Image, según el resultado del prototipo.
- `setup` descarga y extrae artefactos en streaming, con buffers y concurrencia acotados; no carga archivos completos en memoria.
- La CLI distingue sus propios recursos de los procesos hijos y reporta/mide el árbol de procesos en los benchmarks.
- `package` expone configuración de heap y paralelismo de Native Image sin presentar `-Xmx` como límite de RSS ni `--parallelism` como cuota absoluta de CPU.
- Cuando Native Image produce `BuildOutputJSONFile`, la CLI conserva y procesa esa salida estructurada; no parsea el texto humano variable para extraer métricas.
- Las fases de build no se ejecutan simultáneamente por defecto hasta validar el consumo combinado.


- `doctor` es no destructivo y separa requisitos de host, desarrollo y empaquetado.
- `setup` presenta un plan previo con descargas y espacio estimado antes de modificar el entorno.
- Las descargas se verifican antes de activarse y las actualizaciones conservan una ruta de rollback.
- La falta de espacio, fallo de red, proxy/TLS y Ctrl+C producen salida clara y no dejan el toolchain previo inutilizable.
- El mismo artefacto canónico no se descarga dos veces por estar solicitado mediante aliases/versiones equivalentes.
- La CLI funciona como ejecutable independiente y no requiere editar dotfiles ni ser cargada como función de shell.
- Una modificación opcional de PATH conserva el valor existente y puede revertirse.
- Existe una inspección de caché y un mecanismo de limpieza que no borra toolchains referenciadas por proyectos.
- Una descarga/instalación/actualización interrumpida no expone una toolchain parcial como activa.
- Las operaciones mutadoras registran estado recuperable; `doctor` informa operaciones incompletas y `recover` las resuelve de forma idempotente.
- Una descarga solo se reanuda cuando el servidor y sus validadores demuestran que se trata de la misma representación; en otro caso se reinicia.
- En el MVP, la reanudación HTTP de artefactos JWeb solo se permite con ETag fuerte + If-Range; ETag débil o ausencia de ETag implica reiniciar desde cero.
- Una respuesta 206 solo se anexa si Content-Range empieza en el tamaño real del parcial y concuerda con el tamaño esperado; una respuesta 200 nunca se anexa y se trata como descarga completa desde byte cero.
- Una respuesta 416 nunca valida por sí sola el artefacto; comprobar longitud y SHA-256 contra metadata confiable.
- El sidecar de descarga no es fuente de confianza: versión, longitud y SHA-256 esperados provienen de un catálogo autenticado. No persistir credenciales ni URLs firmadas.
- La extracción valida rutas y enlaces para impedir que una entrada del archivo escriba fuera de staging.
- La versión previa permanece disponible hasta que la nueva esté verificada, validada y promovida.
- La CLI coordina procesos hijos y, tras cancelar, no deja procesos de la operación ejecutándose sin informar del fallo de terminación.
- Operaciones concurrentes sobre la misma toolchain se serializan mediante locks del sistema operativo.
- Las pruebas de recuperación incluyen interrupciones por fase, falta de espacio, red cortada, checksum incorrecto, extracción maliciosa, concurrencia y terminación de procesos hijos.

### Aplicación — v0.1

- React puede invocar un comando Java asíncrono.
- Java puede emitir un evento consumible por el frontend.
- Se gestionan respuestas, errores y tipos.
- Los assets locales funcionan en producción sin servidor HTTP local para el bridge.
- El ejecutable Native Image arranca sin JVM externa.

### Seguridad — v0.1, salvo lo marcado

- El frontend no puede invocar métodos no registrados.
- Orígenes externos no reciben privilegios locales por defecto.
- Permisos de filesystem están acotados.
- **(Fase 2)** Descargas de toolchains/binarios se verifican.

### Rendimiento — v0.1

- Benchmark reproducible frente a Tauri.
- Reporte de memoria total, CPU, arranque y tamaño.
- El proyecto no se declara “ligero” hasta que las mediciones lo respalden.

---

# 14. Fuentes de referencia

Fuentes consultadas para esta versión del documento. Las páginas de versiones y toolchains deben volver a verificarse antes de una implementación, porque pueden cambiar.

## Arquitectura y WebView

- [Tauri 2 — Architecture](https://v2.tauri.app/concept/architecture/)
- [Avaje Webview — GitHub](https://github.com/avaje/avaje-webview)
- [Avaje Webview — API y ejemplos](https://github.com/avaje/avaje-webview#how-to-use)
- [Neutralinojs — Introduction](https://neutralino.js.org/docs/)
- [Neutralinojs — Architecture](https://neutralino.js.org/docs/contributing/architecture/)
- [Neutralinojs — Extensions](https://neutralino.js.org/docs/how-to/extensions-overview/)
- [JavaFX WebView — JavaFX 25 API](https://openjfx.io/javadoc/25/javafx.web/javafx/scene/web/WebView.html)
- [JavaFX WebEngine — API](https://openjfx.io/javadoc/25/javafx.web/javafx/scene/web/WebEngine.html)

## Java, FFM y Native Image

- [Oracle Java SE Support Roadmap](https://www.oracle.com/java/technologies/java-se-support-roadmap.html)
- [Oracle — Java 25 release](https://www.oracle.com/news/announcement/oracle-releases-java-25-2025-09-16/)
- [GraalVM JDK 25 — Native Image](https://www.graalvm.org/jdk25/reference-manual/native-image/)
- [GraalVM — Native Image Build Output / Build Resources](https://www.graalvm.org/latest/reference-manual/native-image/overview/BuildOutput/)
- [Oracle GraalVM JDK 25 — Native Image Build Output](https://docs.oracle.com/en/graalvm/jdk/25/docs/reference-manual/native-image/overview/BuildOutput/)
- [GraalVM JDK 25 — FFM support in Native Image](https://www.graalvm.org/jdk25/reference-manual/native-image/native-code-interoperability/ffm-api/)
- [GraalVM Native Build Tools — Maven and Gradle plugins](https://graalvm.github.io/native-build-tools/)
- [GraalVM JDK 25 — Linux requirements](https://www.graalvm.org/jdk25/getting-started/linux/)
- [GraalVM JDK 25 — Windows requirements](https://docs.oracle.com/en/graalvm/jdk/25/docs/getting-started/windows/)
- [GraalVM JDK 25 — macOS requirements](https://docs.oracle.com/en/graalvm/jdk/25/docs/getting-started/macos/)

## Toolchains y package managers

- [Apache Maven Wrapper](https://maven.apache.org/tools/mavenwrapper.html)
- [Gradle Wrapper](https://docs.gradle.org/current/userguide/gradle_wrapper.html)
- [pnpm — package.json](https://pnpm.io/package_json)
- [Node.js — Release schedule](https://github.com/nodejs/Release)
- [Node.js 24.24.0 — download archive index and file sizes](https://nodejs.org/download/release/v24.24.0/)
- [Eclipse Temurin — JDK releases and download sizes](https://adoptium.net/temurin/releases)
- [GraalVM Community 25i6 — expanded release assets and checksums](https://github.com/graalvm/graalvm-ce-builds/releases/expanded_assets/graal-25.6.5.1)
- [Oracle JDK downloads — JDK 25 file sizes](https://www.oracle.com/java/technologies/downloads/)
- [Apache Maven 3.10.3 — release report and exact binary ZIP size](https://releases.apache.org/report/maven/3.10.3/binaries/apache-maven-3.10.3-bin.zip)
- [Gradle distributions — versioned `bin` and `all` archives](https://services.gradle.org/distributions/)

## Instalación y sistema operativo

- [Flatpak — Sandbox permissions](https://docs.flatpak.org/en/latest/sandbox-permissions.html)
- [Flatpak — Command reference](https://docs.flatpak.org/en/latest/flatpak-command-reference.html)
- [XDG Base Directory Specification](https://specifications.freedesktop.org/basedir/)
- [Microsoft — WebView2 Evergreen vs Fixed Version](https://learn.microsoft.com/en-us/microsoft-edge/webview2/concepts/evergreen-vs-fixed-version)
- [GraalVM — Native Image prerequisites](https://www.graalvm.org/jdk25/reference-manual/native-image/)
- [Ubuntu 24.04 — `libwebkitgtk-6.0-4` package size and installed size](https://packages.ubuntu.com/noble/amd64/libs/libwebkitgtk-6.0-4)
- [GraalVM JDK 25 — Native Image Build Overview](https://www.graalvm.org/jdk25.6/reference-manual/native-image/overview/Build-Overview/)
- [GraalVM JDK 25 — Native Image Build Output and resource statistics](https://www.graalvm.org/jdk25/reference-manual/native-image/overview/BuildOutput/)
- [GraalVM JDK 25 — Native Image command-line options](https://www.graalvm.org/jdk25.6/reference-manual/native-image/overview/Options/)
- [Oracle GraalVM JDK 25 — Native Image build resources, memory limits and parallelism](https://docs.oracle.com/en/graalvm/jdk/25/docs/reference-manual/native-image/overview/BuildOutput/)
- [GraalVM JDK 25 — Native Image Build Output and resource statistics](https://www.graalvm.org/jdk25/reference-manual/native-image/overview/BuildOutput/)
- [GraalVM — Native Image Build Configuration and builder memory](https://www.graalvm.org/reference-manual/native-image/overview/BuildConfiguration/)
- [Linux `rename(2)` — atomic replacement semantics](https://man7.org/linux/man-pages/man2/rename.2.html)
- [Microsoft — MSIX package volumes and side-by-side staging](https://learn.microsoft.com/en-us/windows/msix/package/package-volumes)
- [APT — package metadata and installation size (Ubuntu package index)](https://packages.ubuntu.com/)

## Recuperación, integridad y operaciones atómicas

- [The Update Framework (TUF) Specification 1.0.37](https://theupdateframework.github.io/specification/latest/)
- [TUF — detailed client workflow and recoverability after failed update steps](https://theupdateframework.github.io/specification/latest/#detailed-client-workflow)
- [RFC 9110 §13.1.5 — If-Range](https://www.rfc-editor.org/rfc/rfc9110.html#section-13.1.5)
- [RFC 9110 §14 — Range Requests](https://www.rfc-editor.org/rfc/rfc9110.html#section-14)
- [Everything curl — Resuming and ranges](https://everything.curl.dev/usingcurl/downloads/resume.html)
- [MDN — HTTP Range Requests, 200/206/416 and resume behavior](https://developer.mozilla.org/en-US/docs/Web/HTTP/Guides/Range_requests)
- [RFC 9110 §13.1.5 — strong If-Range validator semantics](https://www.rfc-editor.org/rfc/rfc9110.html#section-13.1.5)
- [RFC 9110 §14 — Range, Accept-Ranges and Content-Range](https://www.rfc-editor.org/rfc/rfc9110.html#section-14)
- [TUF Specification — Targets metadata with trusted length and hashes](https://theupdateframework.github.io/specification/latest/#targets)
- [Go — toolchain downloads and version selection](https://go.dev/doc/toolchain)
- [Go Modules Reference — checksum database and downloaded artifact verification](https://go.dev/ref/mod#authenticating)
- [Linux `rename(2)` — atomic replacement semantics](https://man7.org/linux/man-pages/man2/rename.2.html)
- [Linux `flock(2)` — advisory file locks and network filesystem notes](https://man7.org/linux/man-pages/man2/flock.2.html)
- [Microsoft — Moving and Replacing Files](https://learn.microsoft.com/en-us/windows/win32/fileio/moving-and-replacing-files)
- [Microsoft — Job Objects](https://learn.microsoft.com/en-us/windows/win32/procthread/job-objects)
- [Java SE 25 — ProcessHandle and descendants](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/lang/ProcessHandle.html)
- [OWASP — Path Traversal Prevention, Archive Extraction](https://cheatsheetseries.owasp.org/cheatsheets/Path_Traversal_Prevention_Cheat_Sheet.html#archive-extraction)
- [SQLite — Atomic Commit and crash recovery](https://www.sqlite.org/atomiccommit.html)

## Cachés de gestores y almacenamiento de dependencias

- [npm — cache documentation](https://docs.npmjs.com/cli/cache/)
- [pnpm — motivation: content-addressable store and disk savings](https://pnpm.io/motivation)
- [pnpm — store prune](https://pnpm.io/cli/store)
- [Gradle 9.9.4 — managed directories and automatic cache cleanup](https://docs.gradle.org/9.9.4/userguide/directory_layout.html)
- [Gradle 9.9.4 — dependency cache](https://docs.gradle.org/9.9.4/userguide/dependency_caching.html)
- [Gradle 9.9.4 — recommend binary-only distribution](https://docs.gradle.org/9.9.4/userguide/best_practices_performance.html)
- [Maven — configuring the local repository](https://maven.apache.org/guides/mini/guide-configuring-maven.html)



## Investigación comparativa de instaladores y gestores

- [Flutter — Install with VS Code](https://docs.flutter.dev/install/with-vs-code)
- [Flutter — Windows desktop setup](https://docs.flutter.dev/platform-integration/windows/setup)
- [Flutter — installation troubleshooting](https://docs.flutter.dev/install/troubleshoot)
- [Flutter issue #176497 — upgrade stalls with disk full (2025)](https://github.com/flutter/flutter/issues/176497)
- [Flutter issue #76639 — cache growth after upgrades (2021, historical)](https://github.com/flutter/flutter/issues/76639)
- [Tauri — prerequisites by OS/distribution](https://tauri.app/start/prerequisites/)
- [Wails v3 — installation and doctor](https://wails.io/quick-start/installation/)
- [Wails v3 — platform compatibility](https://wails.io/faq/)
- [Wails v3 — roadmap and legacy GTK3 policy](https://wails.io/status/)
- [rustup — installation profiles](https://rust-lang.github.io/rustup/concepts/profiles.html)
- [rustup issue #4663 — duplicate toolchain downloads](https://github.com/rust-lang/rustup/issues/4663)
- [rustup issue #4548 — toolchain garbage collection proposal](https://github.com/rust-lang/rustup/issues/4548)
- [rustup issue #1712 — proxy tunnel/authentication](https://github.com/rust-lang/rustup/issues/1712)
- [nvm — troubleshooting and shell initialization](https://github.com/nvm-sh/nvm#troubleshooting-on-linux)
- [Volta issue #1933 — Windows PATH handling](https://github.com/volta-cli/volta/issues/1933)
- [Nix — installation methods and limitations](https://nixos.org/download/)
- [Go — toolchain selection and downloads](https://go.dev/doc/toolchain)
- [Flatpak — sandbox suitability for CLI applications](https://docs.flatpak.org/en/latest/introduction.html)


## Catálogo de toolchains y cadena de suministro

- [TUF Specification 1.0.37](https://theupdateframework.github.io/specification/latest/)
- [TUF — Roles and metadata](https://theupdateframework.org/docs/metadata/)
- [TUF — Getting started and official implementation list](https://theupdateframework.com/docs/getting-started/)
- [TUF — Client conformance results (20-12-2026)](https://theupdateframework.github.io/tuf-conformance/)
- [Sigstore Java client documentation](https://docs.sigstore.dev/language_clients/java/)
- [sigstore-java repository](https://github.com/sigstore/sigstore-java)
- [Node.js release process — signed SHASUMS256.txt](https://github.com/nodejs/node/blob/main/doc/contributing/releases.md)
- [Adoptium — GPG verification and API signatures](https://adoptium.net/installation/gpg-verification)
- [Apache — verifying releases](https://www.apache.org/info/verification)
- [Apache Maven downloads — signatures and checksums](https://maven.apache.org/download.cgi)
- [Gradle Wrapper — distribution and JAR verification](https://docs.gradle.org/current/userguide/gradle_wrapper.html)
- [Gradle — Securing the Build Tool](https://docs.gradle.org/current/userguide/securing_build_tool.html)
- [mise registry — curated tool records and verification indicators](https://mise.jdx.dev/registry)
- [asdf — plugin creation and executable plugin scripts](https://asdf-vm.com/plugins/create.html)

---

# 15. Resumen ejecutivo para retomar el proyecto

**Estado actual (23-12-2026, ADR 0001):** el proyecto es **Erid**. La CLI, el instalador y TUF (bloque 7) pasan a Fase 2. La Fase 1 es un vertical slice en Linux con Java 25, Avaje Webview y React/Vite; ya funciona en JVM y Native Image y se ha comparado con Tauri 2, que sale mejor en arranque, memoria y tamaño (3.8). En Linux ya carga los assets con origen propio `erid://localhost`. El [ADR 0002](docs/adr/0002-avaje-webview-adoption-and-upstream-strategy.md), en estado «Propuesto», cierra la exploración arquitectónica; la API de la v0.1 (`docs/design/webview-api.md`) está aprobada y el prototipo está hecho: `framework/` la implementa para Linux, con CSP estricta y modo desarrollo (3.8). La licencia es **Apache-2.0**.

La idea es un framework open source de escritorio con **Java local como backend y frontend web**, inspirado en Tauri por su consumo contenido y uso del WebView del sistema.

La hipótesis técnica principal es **Java 25 + GraalVM Native Image + FFM + WebView nativo**, con Avaje Webview como biblioteca candidata para un primer prototipo. Java 25 es una baseline propuesta; Avaje aún no está seleccionado definitivamente.

La CLI debe ser autónoma y sencilla de instalar. En Linux, la propuesta principal es un bootstrapper Bash pequeño que instala un binario nativo por usuario; Nix Flake será una integración opcional. Flatpak no será el instalador principal de la CLI porque el sandbox complica el acceso a proyectos, procesos y toolchains del host. Puede evaluarse posteriormente como formato para aplicaciones finales.

El desarrollador debe poder elegir Maven o Gradle y npm o pnpm. Se usarán wrappers para Maven/Gradle y la CLI orquestará las herramientas, sin reemplazarlas. React + Vite + TypeScript será la plantilla inicial, no una limitación conceptual del runtime.

La instalación debe ser fácil, pero también se reconoce el tamaño y consumo de recursos como limitantes que deben definirse antes de implementar el instalador. Se separarán el tamaño del bootstrapper/CLI, la instalación mínima, toolchains, cachés, espacio temporal, consumo de los comandos y recursos de compilación Native Image. Se propone una instalación CLI-only y descarga bajo demanda; no hay umbrales numéricos aprobados. Native Image puede consumir memoria y CPU significativas durante la compilación, por lo que ese proceso debe medirse y permitir control de recursos. La sección 7.13 separa consumo de la CLI, toolchain manager, herramientas frontend/Java y Native Image. La documentación oficial de GraalVM JDK 25 permite controlar el heap del builder mediante opciones JVM `-J` y el paralelismo mediante `--parallelism`; el heap no equivale al RSS total. Se propone capturar métricas del árbol de procesos, usar la salida JSON de Native Image y no parsear su salida humana. Las descargas/extracciones deben ser streaming y con concurrencia limitada; las fases de build no deberían ejecutarse en paralelo por defecto hasta medir el pico combinado. No hay umbrales de RAM/CPU ni perfiles de recursos aprobados. La línea base de almacenamiento consultada el 22-12-2026 encontró, como ejemplos concretos, GraalVM Community 25i6 Linux x64 de 302 MB, Temurin JDK 25 Linux x64 de 141 MB, Node 24.24 Linux x64 de 32 MB, Maven 3.10.3 de 9 MB y Gradle 9.9.4 BIN de 128.81 MB. Son tamaños comprimidos de versiones/artefactos concretos, no tamaños instalados ni límites aprobados. Un paquete Ubuntu de WebKitGTK por sí solo declara 24.72 MB de descarga y 92.344 MB instalado, sin incluir toda la cadena de dependencias. Se debe evitar gestionar dos JDK por defecto: GraalVM puede actuar como JDK completo para proyectos que necesitan Native Image; también se puede reutilizar un JDK externo para desarrollo y descargar GraalVM solo al empaquetar. Los escenarios y las cifras pendientes están detallados en 7.11. La sección 7.12 distingue huella persistente de pico temporal, define modelos conceptuales para instalación/actualización/Native Image y propone instalaciones inmutables en staging, promoción tras validación y limpieza segura. Los tamaños extraídos, el pico temporal y la retención de versiones siguen pendientes de medición; no se han aprobado umbrales. Las cachés de npm/pnpm/Maven/Gradle deben permanecer bajo control de sus gestores, sin duplicarlas ni borrarlas desde `jweb clean`.

La investigación comparativa de instaladores añade riesgos concretos a prevenir: Flutter documenta fallos de diagnóstico y un caso de actualización poco visible con disco lleno; Tauri y Wails exponen dependencias nativas distintas por SO/distribución y cambios de WebKit; rustup tiene propuestas/issues sobre deduplicación y GC de toolchains y casos de proxies; nvm depende de inicialización del shell; Volta tuvo un reporte de truncamiento de PATH en Windows; Nix multi-user requiere root/daemon y es más difícil de retirar. Como patrones positivos, se consideran los perfiles mínimos de rustup y la selección/descarga verificadas de toolchains por proyecto de Go. Estos son estudios de caso, no medidas de frecuencia. El instalador deberá tener preflight de espacio, caché deduplicada, recuperación atómica, errores visibles, CLI independiente de shell y modificaciones de PATH opt-in.

El instalador también debe ser transaccional y recuperable: descargas `.part` verificadas, extracción en staging aislado, journal de operación, locks, toolchains inmutables y promoción/actualización de referencia solo después de validar. La cancelación controlada puede limpiar recursos; SIGKILL o pérdida de energía requieren recuperación en la siguiente ejecución. La reanudación HTTP solo se permite con Range/If-Range y validadores compatibles. Se propone `jweb recover` y fault injection antes de afirmar robustez. Estas decisiones siguen propuestas por validar, sin implementación ni garantías de durabilidad aprobadas todavía.
La política de descargas parciales de 7.15 fue aprobada por el usuario el 23-12-2026 para el MVP: reanudar solo con ETag fuerte + If-Range; `Accept-Ranges` es orientativo, no garantía; comprobar `Content-Range`/longitud en 206; tratar 200 como descarga completa desde cero; tratar 416 solo como señal para verificar tamaño y hash; rechazar ETag débil o ausencia de validador para reanudación. El SHA-256 y longitud esperados deben proceder de metadata autenticada; el ETag no es una firma. No persistir URLs firmadas ni credenciales. Permanecen pendientes TTL/cuotas, formato del catálogo confiable, retries, redirects, journal, implementación y pruebas.


La sección 7.17 evalúa el lenguaje/cliente TUF de la CLI. La fotografía oficial TUF del 23-12-2026 02:00 UTC muestra `go-tuf` 98 % (117 pass, 0 fail, 2 xfailed), `sigstore-java` 79 % (94 pass, 0 fail, 25 xfailed) y `sigstore-rust` 100 % (119 pass). La recomendación provisional para prototipo es una CLI completa en Go con `go-tuf/v2`, evitando helper adicional; Rust con `sigstore-tuf` queda como alternativa comparativa. No se recomienda por ahora Java + `sigstore-java` como cliente TUF genérico ni Java CLI + helper. Tanto go-tuf `DownloadTarget` (`[]byte`) como Rust `Updater::download_target` (`Vec<u8>`) hacen buffering del target completo; para archivos grandes JWeb necesita resolver target metadata autenticada y usar un descargador streaming propio que aplique longitud/hash TUF y la política ETag fuerte + If-Range aprobada. Se registra también el problema separado de bootstrap: TUF dentro de la CLI no autentica por sí solo la primera descarga de esa CLI. Ningún lenguaje queda aprobado; se requieren prototipos y métricas.

La sección 7.16 investiga el catálogo confiable de toolchains. La propuesta distingue catálogo declarativo, metadata autenticada y artefacto. TUF 1.0.37 es la referencia principal para roles Root/Targets/Snapshot/Timestamp, expiración, rollback, freeze, delegaciones y hashes/tamaños de targets; aún no se ha aprobado implementarlo ni seleccionado cliente. La página oficial de TUF lista clientes Python, Go, JavaScript y Rust, pero no un cliente Java generalista. `sigstore-java` integra TUF para raíces de confianza de Sigstore y aparece en la conformidad del 23-12-2026 con 94 aprobadas, 0 fallidas y 25 xfailed (79 %); su API pública estable no permite asumir que sea cliente genérico para JWeb. La sección 7.17 evalúa Java, Go, Rust y helper nativo; recomienda provisionalmente prototipar una CLI completa Go con `go-tuf/v2`, sin aprobar aún el lenguaje. `sigstore-tuf` Rust es alternativa de prototipo. Ambos descargadores integrados bufferizan targets completos, por lo que JWeb debe investigar un camino streaming. El catálogo debe ser curado y declarativo, no ejecutar scripts externos; registrar versión exacta, plataforma/ABI, longitud, SHA-256, URLs/mirrors, licencia, procedencia y método de verificación upstream. Node, Adoptium y Maven documentan mecanismos de checksum/firma; Gradle permite fijar checksum en sus wrappers. `jweb.lock` y canales que resuelven a versiones exactas se proponen para reproducibilidad. Formato, raíz y custodia de claves, TUF cliente, modo offline, revocaciones, canales y lockfile permanecen pendientes; ver sección 7.16.

La primera meta no es implementar todo Tauri. Es demostrar una aplicación React que invoque Java mediante un bridge, cargue assets locales y pueda compilarse a Native Image sin JVM externa. Después se compara con Tauri en memoria total, CPU, arranque, tamaño y estabilidad. Los umbrales de rendimiento, el build system del repositorio, los presupuestos de instalación y varias decisiones de distribución permanecen pendientes; el nombre (Erid) y la licencia (Apache-2.0) están decididos.

**Próximo paso técnico recomendado:** el prototipo vertical en Linux, Native Image y el benchmark frente a Tauri **ya están hechos**. La CI (JVM y Native Image en Ubuntu 24.04) está hecha. Los pendientes del framework están en 3.8.

---

# 16. Registro de cambios del documento

| Fecha | Cambio | Estado |
|---|---|---|
| 22-12-2026 | Creación inicial de `PROJECT_TRUTH.md` con el contexto del framework, hipótesis técnica, componentes, CLI, instalación, riesgos y decisiones pendientes. | Registrado |
| 22-12-2026 | Refinamiento del instalador: se reconoce el tamaño y consumo de recursos como limitantes obligatorios por definir antes de implementar. Se separan bootstrapper, CLI, instalación mínima, toolchains, caché, espacio temporal, comandos y compilación Native Image. Se agregan principios de instalación bajo demanda, perfiles conceptuales y criterios de medición sin inventar umbrales numéricos. | Registrado; presupuestos cuantitativos pendientes |
| 22-12-2026 | Investigación comparativa de instaladores: Flutter (dependencias por target, PATH, disco lleno y caché), Tauri (toolchains nativas y paquetes por distro), Wails v3 (Go/WebKitGTK y compatibilidad por versión), rustup (perfiles, duplicación/GC y proxy), nvm (shell initialization), Volta (reporte de PATH en Windows), Nix (root/daemon/desinstalación) y Go (descarga de toolchains por módulo como patrón positivo). Se añaden requisitos propuestos para preflight de espacio, deduplicación, perfiles mínimos, integridad, atomicidad, diagnóstico y recuperación. | Investigación registrada; requisitos aún por validar |
| 22-12-2026 | Línea base de almacenamiento: tamaños publicados de GraalVM Community 25i6, Temurin JDK 25, Oracle JDK 25, Node.js 24.24, Maven 3.10.3, Gradle 9.9.4 y el paquete WebKitGTK de Ubuntu 24.04. Se calcularon subtotales ilustrativos de descarga, se distinguieron de espacio extraído/instalado y se registró el riesgo de duplicar Temurin + GraalVM. Se agregaron fuentes, escenarios parciales y mediciones pendientes. | Investigación registrada; sin umbrales aprobados ni decisiones de proveedor/build tool |
| 22-12-2026 | Investigación de espacio instalado y picos temporales: se separan huella persistente, descarga, staging, versiones previas, temporales de Native Image y cachés de gestores. Se documentan los modelos conceptuales de espacio para instalación/actualización/build, el uso de staging inmutable con validación antes de promoción, recuperación ante falta de espacio, limpieza diferenciada de cachés JWeb y cachés externas, y riesgos de hard links/GC. Se incorporan fuentes de GraalVM, npm, pnpm, Gradle, Maven, POSIX rename y MSIX side-by-side staging. | Investigación/propuestas registradas; tamaños extraídos, picos, retención y umbrales pendientes de medición/aprobación |
| 22-12-2026 | Investigación de fallos, cancelación y recuperación del instalador: se define una máquina de estados propuesta, journal por operación, descarga parcial con reanudación condicionada a Range/If-Range y validador fuerte, verificación de hash/firma, extracción segura en staging, toolchains inmutables, promoción/commit separado, rollback, recuperación idempotente, locks, supervisión de procesos hijos y pruebas de fault injection. Se incorporan referencias de TUF 1.0.37, RFC 9110, Linux rename/flock, Microsoft ReplaceFile/Job Objects, Java ProcessHandle, OWASP y SQLite. No se aprueban todavía el formato del journal, las APIs concretas por plataforma, la política de reanudación, los límites de espera, TUF ni el actualizador de CLI. | Investigación/propuestas registradas; implementación y pruebas pendientes |
| 22-12-2026 | Investigación de RAM/CPU del instalador y Native Image: se separan recursos de la CLI, gestor de toolchains, herramientas frontend/Java, Native Image y aplicación final. Se documentan los controles oficiales `-J-Xmx`, `-J-XX:MaxRAMPercentage` y `--parallelism`, la diferencia entre heap y RSS, la salida JSON de métricas, y el ejemplo documental de GraalVM JDK 25 que muestra 1.93 GB Peak RSS en un entorno concreto (no generalizable). Se proponen descargas/extracciones streaming con concurrencia acotada, fases de build secuenciales por defecto hasta medir, perfiles de recursos candidatos y benchmark por árbol de procesos. No se aprueban umbrales ni perfiles predeterminados. | Investigación/propuestas registradas; presupuesto de RAM/CPU y valores predeterminados pendientes de medición/aprobación |

| 23-12-2026 | Política de descargas parciales y reanudación aprobada por el usuario para el MVP: reanudar solo con ETag fuerte + If-Range; `Accept-Ranges` es indicativo, no garantía; validar `Content-Range`/longitud en 206; tratar 200 como descarga completa desde byte cero; verificar tamaño y SHA-256 ante 416; reiniciar si falta ETag fuerte o es débil. El hash y tamaño esperados provienen de metadata autenticada; ETag no sustituye integridad/autenticidad; no persistir credenciales ni URLs firmadas. Siguen pendientes catálogo/raíz de confianza, TTL/cuotas, retries/backoff, redirects, journal, implementación y pruebas. Fuentes: RFC 9110, MDN, TUF y Go docs. | Decisión aprobada; implementación y validación pendientes |

| 23-12-2026 | Investigación del catálogo confiable de toolchains: se separan catálogo declarativo, metadata autenticada y binario; se documenta TUF 1.0.37 y sus roles, caducidad, rollback/freeze y targets con longitud/hash; se comparan mecanismos upstream de Node, Adoptium, Apache Maven y Gradle; se estudia Sigstore Java (integración TUF limitada y conformidad publicada 94 aprobadas/0 fallidas/0 skipped/25 xfailed; 79 %) y la lista oficial de clientes TUF; se proponen registros de toolchain por SO/arquitectura/ABI, verificación upstream, `jweb.lock`, canales resueltos a versiones exactas y prohibición de scripts arbitrarios en metadata. No se decide todavía TUF como implementación, cliente Java/Go/Rust, formato del catálogo, raíz/custodia de claves, umbrales, expiraciones, modo offline, revocaciones ni política de canales. | Investigación y propuestas registradas; decisiones pendientes |

| 23-12-2026 | Evaluación de implementaciones y lenguaje de CLI TUF: se compara `sigstore-java` (79 % de conformidad, API pública estable orientada a KeylessSigner/Verifier y limitaciones para repositorios TUF genéricos), `go-tuf/v2` (98 %, Apache-2.0, Updater genérico, concurrencia no segura y refresh parcial requiere instancia nueva), `sigstore-tuf` Rust (100 %, puro Rust, modular pero especializado en Sigstore/pre-1.0) y CLI Java con helper nativo (doble binario, IPC, releases y complejidad Native Image). Se detecta que `go-tuf DownloadTarget` devuelve `[]byte` y bufferiza el target; `sigstore-tuf download_target` devuelve `Vec<u8>` y también bufferiza. Se propone provisionalmente prototipar CLI Go completa con `go-tuf/v2` y descargador streaming propio; Rust queda alternativa a comparar. Se añade el problema de bootstrap: TUF dentro de la CLI no autentica la primera descarga de la CLI. No se aprueba aún lenguaje ni cliente. | Investigación y recomendación provisional; decisión pendiente |
| 23-12-2026 | Etapa 1 de la comparativa Go/Rust: auditoría del entorno. Se añade la nota 7.17.12 (Go, Rust y Cargo ausentes del PATH; `go-tuf/v2` v2.6.0 requiere Go 1.27; `sigstore-tuf` usa `aws-lc-rs` por defecto). No se aprueba ninguna elección de lenguaje, biblioteca, catálogo ni arquitectura. | Observaciones registradas; decisiones sin cambios |
| 23-12-2026 | Etapa 2 de la comparativa Go/Rust: se añade 7.17.13 con el camino para streaming, diferencias de comportamiento entre `go-tuf/v2` y `sigstore-tuf`, dependencias, licencias, avisos OSV y requisitos comunes propuestos. Sin ejecución ni benchmarks. | Investigación y propuestas registradas; decisiones sin cambios |
| 23-12-2026 | Se aprueba el diseño revisado de la PoC Go/Rust y se autoriza la Etapa 4. Se registran en 7.17.14 sus parámetros experimentales. No cambia 7.15 ni se elige lenguaje, biblioteca, catálogo o arquitectura. | Parámetros experimentales aprobados; Etapa 4 completada |
| 23-12-2026 | Cierre de la Etapa 4: se registra en 7.17.15 el resultado funcional de ambos prototipos, las conductas observadas, la diferencia en el tratamiento de la raíz almacenada, los escenarios sin probar y la falta de revisión independiente; en 7.15.9 se anota que los redirects siguen pendientes. Sin benchmarks ni cambios de política. | Observaciones registradas; decisiones sin cambios |
| 23-12-2026 | Etapa 5 aprobada con orden B → A → C y pausa entre bloques; el harness solo se amplía para B; corregir prototipos, descargar musl o imágenes, escribir benchmarks e iniciar A o C requieren autorización. Revisión independiente de solo lectura aprobada antes de los benchmarks. | Aprobado; bloques A y C no iniciados |
| 23-12-2026 | Bloque B ejecutado; resultados en 7.17.16. Defectos reproducidos y sin corregir. | Pendiente de revisión |
| 23-12-2026 | Se autoriza corregir en los prototipos los defectos 1, 3, 4 y 5 y preparar, sin implementarla, una propuesta para el defecto 2. No autoriza los bloques A ni C. | Aprobado |
| 23-12-2026 | Correcciones aplicadas y validadas; resultados y límites en 7.17.17. Defecto 2 sin corregir; carrera con enlaces duros al reanudar abierta. | Pendiente de revisión |
| 23-12-2026 | ADR 0001: el proyecto se llama Erid; Go (`go-tuf/v2` 2.6.0) seleccionado provisionalmente para Fase 2 y Rust archivado; PoC de TUF cerrada sin bloques A ni C; 7.7 a 7.17 pasan a Fase 2 y 7.17 se reubica en el bloque 7; la Fase 1 es el vertical slice en Linux. | Aprobado |
| 23-12-2026 | Se extiende la marca de Fase 2 a 7.1–7.6 (todo el bloque 7), se separan en §13 los criterios de v0.1 y de Fase 2, se actualiza la instrucción 4 de §0 y se corrige en el ADR 0001 la cifra de dependencias de Rust. | Aprobado |
| 23-12-2026 | Maven es la herramienta de build del vertical slice de Fase 1 (`vertical-slice/`). No decide el soporte a Gradle ni el build definitivo del repositorio. | Aprobado |
| 23-12-2026 | Se añade 3.8 con la evidencia del vertical slice en JVM y Native Image (mediciones, tres ajustes de GraalVM 25, límites observados de Avaje 1.0-RC1 y enlazado dinámico), con referencias desde 0, 3.5, 12.1 y 15. | Evidencia registrada; Avaje sin decidir; comparación con Tauri pendiente |
| 23-12-2026 | Se actualiza 3.8 con la comparación Erid nativo / Erid JVM / Tauri 2: Tauri sale mejor en arranque, PSS, tamaño del binario y recompilación; Erid en compilación limpia. Se registra el reparto orientativo de la diferencia del proceso principal. | Evidencia registrada; sin cambios de decisión |
| 23-12-2026 | Se añade a 3.8 el origen propio `erid://localhost` en Linux (antes `about:blank`), el requisito de un identificador por aplicación, la evidencia sobre Avaje y los límites actuales; referencias en 3.7, 12.1, 12.2 y 15. | Evidencia registrada; Avaje y protocolo multiplataforma sin decidir |
| 23-12-2026 | Se redacta el ADR 0002 sobre Avaje Webview y la contribución aguas arriba, y se enlaza desde 3.5, 12.2 y 15. | Propuesto; incidencia y PR sin abrir; macOS y Windows sin validar |
| 23-12-2026 | Se aprueba el diseño de `webview-api` y se implementa en `framework/`; 19 comprobaciones en JVM y Native Image. Se registran el requisito de `--exclude-config` y los límites actuales en 0, 3.8 y 15. | Código inicial; macOS y Windows sin soporte |
| 23-12-2026 | Se añaden a 3.8 las 25 comprobaciones con tres formas de cierre, el comportamiento de ventana y cola, la corrección de la caída con `SIGTERM` y la medición de `webview-demo` frente al slice. | Sustituye las 19 comprobaciones y varios límites de la entrada anterior; sin cambios de decisión |
| 23-12-2026 | Se añade a 3.8 la CSP implementada, sus 312 comprobaciones, los hallazgos sobre el proceso web y `[::1]`, y lo que queda sin probar. | Sustituye el límite «sin CSP»; diseño de CSP y modo desarrollo aprobado el mismo día |
| 23-12-2026 | Se añade a 3.8 el modo desarrollo implementado: `devServer` solo en JVM, CSP en `vite.config.ts` con nonce, 340 comprobaciones, control sin cabeceras y lo que queda sin probar. | Sustituye el límite «diseñado y sin implementar»; sin cambios de decisión |
| 23-12-2026 | Se automatizan las cuatro comprobaciones pendientes del modo desarrollo (369 líneas `OK`). | Sustituye la lista «sin probar» del modo desarrollo |
| 23-12-2026 | Se elige la licencia Apache-2.0 para Erid; se añaden `LICENSE` y `README.md` en la raíz. | **Decisión aprobada** |
| 24-12-2026 | Se corrigen 12.2 y 15: la licencia Apache-2.0 ya está decidida y el prototipo vertical ya está hecho. | Corrección de texto desactualizado; sin decisiones nuevas |
| 24-12-2026 | Se añade a 3.8 la auditoría de `4608ca8`, sus correcciones y `SIGTERM` en JVM (24/24). | Mitigación del defecto 1 en la aplicación: **decisión aprobada** |
| 24-12-2026 | Se añade a 3.8 la CI con GitHub Actions y sus primeros resultados, y se actualiza el próximo paso de 15. | Sin cambios de decisión |
| 24-12-2026 | Se añaden a 3.8 la segunda auditoría (`901d6a6`), sus correcciones y la recomendación del hallazgo 11. | Sin cambios de decisión |
| 24-12-2026 | Se registran en 3.8 los resultados en Ubuntu y CI de `c1ddfed` y el modo de autoprueba `return-user`. | Sin cambios de decisión |
| 24-12-2026 | Se registra en 3.8 la corrección del defecto 5 (carga de assets fuera del hilo de GTK). | Sin cambios de decisión |
| 24-12-2026 | El histórico de las tres auditorías pasa de 3.8 a `docs/audits/`; 3.8 queda con el estado vigente y los pendientes. Se registran las correcciones de la tercera (`c1ddfed`). | Sin cambios de decisión |
| 24-12-2026 | Se registran en 3.8 la cuarta auditoría (`cc721e1`) y sus correcciones: tope de cargas, caída antes de la primera página y escenarios de salida. | Sin cambios de decisión |
| 24-12-2026 | Se registran en 3.8 la quinta auditoría (`c0a60ab`) y sus correcciones: tope de cargas por página y control negativo de la salida. | Sin cambios de decisión |
| 25-12-2026 | Se registra en 3.8 el corte `v0.1.0-alpha.1` preparado en el PR #10, con la validación en CI, NixOS, Fedora 45 y Kali Rolling, y lo que queda sin probar. | Sin cambios de decisión; sin tag ni release |
| 25-12-2026 | Se registra en 3.8 la sexta auditoría (`c826b1b`), las decisiones sobre #24 y #25 y el defecto de los scripts clásicos, corregido en el mismo PR. `v0.1.0-alpha.2` en preparación. | #24 y #25: **decisión aprobada** |
| 26-12-2026 | Se registra en 3.8 el corte efectivo de `v0.1.0-alpha.2`, su validación en Fedora 45 y Kali y el aviso en `v0.1.0-alpha.1`. | Sin cambios de decisión |
| 30-12-2026 | [ADR 0003](docs/adr/0003-scoped-permissions.md): permisos acotados para `v0.1.0-alpha.3` (registrar = conceder, permisos de WebKit denegados, URI principal; la API Java de capacidades se difiere al PR 4). La ACL multi-ventana o multi-origen queda fuera de la v0.1. | **Decisión aprobada**; sin implementar |
| 30-12-2026 | Se actualiza Avaje a `1.0-RC2` (respuesta a #165): se retira `--exclude-config` y la metadata de Erid declara solo lo propio. Erid mantiene su `erid://`. Riesgo observado al leer las fuentes de RC2, **no reproducido**: conservar la exclusión con la copia basada en RC1 dejaría sin registrar downcalls de `LinuxAssets`, que se inicializa al cerrar la ventana. | Sin cambios de decisión; macOS y Windows sin probar |
| 31-12-2026 | Se registra en 3.8 la validación de Avaje `1.0-RC2` (PR #14): CI, Fedora 44 y Kali, incluidos 31 fallos no reproducidos. | Sin cambios de decisión |
| 31-12-2026 | ADR 0003, PR 2: nombres de comando estrictos, prefijo `erid:` reservado, parser estricto del puente y rechazos saneados en el log. | Implementado; permisos de WebKit, control de origen y capacidades pendientes |
| 31-12-2026 | ADR 0003, PR 3: permisos de WebKit denegados y control del origen de la URI principal. Se acepta que Avaje evalúe su respuesta al binding también en un origen ajeno. | Implementado; capacidades pendientes. Validado a mano en Fedora 44 y Kali (3.8) |
| 31-12-2026 | El PR 4 del ADR 0003 (`permission_denied`, API `Permissions` y lectura del portapapeles por GDK) pasa a `v0.1.0-alpha.4`; `v0.1.0-alpha.3` se prepara con lo ya fusionado (`af4d776`). | **Decisión aprobada** |
| 31-12-2026 | Se registra en 3.8 el corte efectivo de `v0.1.0-alpha.3` (`0742f7b`), su CI, el tag firmado con una clave distinta de la anterior y la Pre-release sin artefactos. | Sin cambios de decisión |
| 31-12-2026 | ADR 0003, PR 4: `Permissions`, `Capability.CLIPBOARD_READ` y lectura del portapapeles por GDK. Observado en X11 (GTK 4.22.5): transferencias de más de 256 KiB entre aplicaciones GTK4 no terminan, también sin Erid, y pedir texto a quien ofrece una imagen da un flujo vacío. | Implementado; sin validar a mano en Fedora ni Kali |
| 01-01-2027 | Séptima auditoría, hallazgos 26, 28 y 29: estado del tag de `v0.1.0-alpha.1`, [`SECURITY.md`](SECURITY.md) con las claves de firma y procedencia del jar de Avaje `1.0-RC2`. | Sin cambios de decisión |

**Regla de mantenimiento:** cada cambio de alcance, decisión aprobada, propuesta relevante o evidencia que modifique el diseño debe registrarse aquí y en la sección correspondiente. Mantener explícita la diferencia entre confirmado, propuesto, por validar y pendiente de decisión.

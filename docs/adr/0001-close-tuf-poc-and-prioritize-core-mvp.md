# ADR 0001: Cierre de la PoC Go/Rust (TUF), congelamiento de la Fase 2 y priorización del núcleo de Erid

- **Fecha:** 23 de diciembre de 2026
- **Estado:** Aceptado
- **Contexto:** `PROJECT_TRUTH.md` (secciones 1.3, 1.4, 7.15–7.17, 11, 12.3), `INFORME.md`, `PROPUESTA-DEFECTO-2.md`

## Contexto y problema

Durante las etapas 1 a 5 de exploración arquitectónica se realizó una investigación profunda y una prueba de concepto comparativa entre Go (`go-tuf/v2` 2.6.0) y Rust (`sigstore-tuf` 0.18.0) para el futuro gestor de toolchains de la CLI.

Si bien la PoC aportó evidencia técnica sólida, concentró el mayor esfuerzo de ingeniería en la capa de instalación antes de validar la hipótesis central de **Erid**: si un backend en **Java 25 + Avaje Webview + GraalVM Native Image** puede cargar assets locales sin servidor HTTP, comunicarse con React/TypeScript y competir en consumo de memoria (RSS/PSS) frente a Tauri 2.

Continuar extendiendo la PoC de TUF (bloques A/C, mitigación de defecto 2 en Rust, protección contra *hard links* al reanudar) pone en riesgo el criterio rector de tiempo del proyecto (obtener una base útil en menos de un año).

## Decisión

1. **Seleccionar provisionalmente Go (`go-tuf/v2` 2.6.0) para el futuro gestor de toolchains (Fase 2).**
   - Go superó 59/59 pruebas base, 64/64 en el bloque B (tras corregir los defectos de integración 1, 3, 4 y 5), 8/8 en plazos y 28/28 en pruebas de propiedades.
   - Produce un binario estático en Linux sin depender de la `glibc` del entorno de build.
   - Presenta un árbol de dependencias reducido (13 módulos frente a 147 crates de Rust en Linux, contando los de compilación y `aws-lc-rs`; `Cargo.lock` fija 213 paquetes para todas las plataformas).
   - Se descarta **Rust (`sigstore-tuf` 0.18.0)** para evitar asumir el defecto 2 (rollback de targets tras un refresh interrumpido) y el coste de mantener la Alternativa C (reimplementación parcial de la validación de versiones de snapshot).

2. **Cerrar la PoC de TUF y congelar la capa de instalación (secciones 7.7–7.17) como Fase 2 (Post-MVP).**
   - No se ejecutarán los bloques A ni C.
   - No se implementarán mitigaciones del defecto 2 ni protecciones contra *hard links* en descargas parciales durante la etapa de prototipo.
   - La política aprobada de reanudación HTTP (`ETag` fuerte + `If-Range`) permanece válida como especificación para Fase 2, pero **no** es un requisito bloqueante para el MVP v0.1.

3. **Fijar la identidad del proyecto como `Erid`.**
   - Se adopta `Erid` como nombre del framework y del repositorio principal en sustitución del provisional `jweb`.

4. **Priorizar el Vertical Slice del núcleo (Fase 1 / MVP v0.1).**
   - Para el prototipo inicial se asume que el desarrollador ya dispone de JDK/GraalVM 25 y Node/pnpm instalados en el host.
   - El siguiente hito obligatorio es validar en Linux:
     1. Carga de assets estáticos de React + Vite en Avaje Webview sin servidor HTTP local en producción.
     2. Comunicación asíncrona JS ↔ Java con manejo de errores.
     3. Compilación exitosa a GraalVM Native Image sin requerir JVM externa.
     4. Benchmark reproducible (RSS/PSS del árbol de procesos, arranque y tamaño en disco) frente a Tauri 2.

## Consecuencias

- **Positivas:** Se desbloquea inmediatamente el desarrollo del núcleo del framework, se conserva todo el conocimiento de la PoC documentado para Fase 2 y se evita mantener una bifurcación o lógica TUF duplicada en Rust.
- **Negativas / Compensaciones:** La primera versión técnica (v0.1) no contará con CLI autónoma ni descarga verificada de toolchains; la validación de TUF quedará pausada hasta que el benchmark frente a Tauri 2 demuestre la viabilidad de la arquitectura Java + WebView.

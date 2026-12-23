# SPEC — PoC experimental: cliente TUF y descargador streaming

Todo lo aquí descrito es experimental (ver `PROJECT_TRUTH.md` 7.17.14). No define el
framework ni elige Go o Rust. La política de reanudación es la de `PROJECT_TRUTH.md` 7.15.
Los prototipos no comparten código.

## Comandos

```text
tuf-<lang> <refresh|fetch> --repo URL --root FILE --state DIR [--target PATH] [--pause-at PUNTO]
```

- `URL/metadata/` sirve la metadata y `URL/targets/` los artefactos.
- `refresh` actualiza y valida la metadata. `fetch` hace su propio refresh.

## Estado en disco

```text
DIR/metadata/            caché de la biblioteca
DIR/metadata.lock        lock de refresh
DIR/locks/<sha256>.lock  un escritor por artefacto (falla de inmediato)
DIR/partial/<sha256>.part y .json (sidecar)
DIR/store/<sha256>       artefactos verificados
DIR/active               64 hex + "\n", reemplazado con rename
```

## Refresh

- Plazo total de 120 s (actualización más resolución del target).
- Identidad registrada: versión y SHA-256 de root, timestamp, snapshot y targets,
  y las versiones que fija snapshot. Si la caché no coincide con la versión en memoria, error.
- Algoritmos de hash distintos de `sha256` y `sha512` se rechazan.

## Descarga

1. Ruta del target: `[A-Za-z0-9._+-]` en segmentos separados por `/`; ni vacíos, `.` o `..`.
2. Exigir `sha256`. URL: con `consistent_snapshot`, `dir/<sha256>.nombre`.
3. Si `store/<sha256>` existe y su hash coincide, no descargar.
4. `.part`: si su tamaño es el esperado, verificar y usar sin red; si es mayor, descartar;
   si es menor, reanudar solo con sidecar válido del mismo artefacto y repositorio y ETag fuerte.
5. HTTP: `Accept-Encoding: identity`; con offset, `Range` e `If-Range`; sin redirects.
   - 200: empezar desde cero.
   - 206: rango único, inicio igual al offset, total igual a la longitud, mismo ETag.
     Máximo 5 continuaciones.
   - 416: descartar y empezar desde cero una sola vez.
6. El sidecar se escribe antes del primer byte del cuerpo.
7. Tras un fallo o cancelación, el `.part` solo se conserva con ETag fuerte.
   Un fallo de integridad lo descarta siempre.
8. Timeouts: conexión 10 s; inactividad 30 s.

## Activación

1. Verificar longitud y todos los hashes.
2. Comprobar que la metadata original no ha expirado.
3. Refresh nuevo: misma ruta, longitud y hashes. No se exigen versiones idénticas.
   Sin red no se activa (el `.part` se conserva según 7.15). Si cambia, se descarta.
4. Publicar `store/<sha256>` y reemplazar `active`.

Sin `fsync`: la pérdida de alimentación queda fuera del alcance.

## Puntos de pausa (solo pruebas)

`after_headers`, `before_recheck`, `before_publish`, `before_active_rename`.
Al llegar se crea `DIR/paused.<punto>` y se espera a `DIR/resume.<punto>`.

## Salida

Una línea JSON en stdout:

```text
{schema:1, command, result:"ok"|"error", error:null|{code,message},
 target:null|{path,length}, hash:null|{sha256},
 bytes:{transferred,resumed_from}, activated,
 authorization:null|{initial,final}, timings_ms:{tuf_initial,download,verify,tuf_recheck,activate,total}}
```

| Salida | `code` |
|---|---|
| 0 | — |
| 1 | `internal` |
| 2 | `usage` |
| 10 / 11 / 12 / 13 | `signature` / `expired` / `rollback` / `metadata` |
| 14 | `target_not_found` |
| 20 | `integrity`, `unsupported_hash`, `invalid_target` |
| 21 | `authorization_changed` |
| 30 | `network`, `http` |
| 40 | `disk` |
| 41 | `locked` |
| 130 | `cancelled` |

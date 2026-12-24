package dev.erid.webview;

import java.io.IOException;
import java.util.Optional;

/**
 * <p>{@link #load} y la lectura de {@link Asset.Body} <strong>se ejecutan en un hilo virtual</strong>,
 * uno por petición: pueden bloquear sin detener la ventana. <strong>Pueden llamarse en paralelo</strong>,
 * así que la implementación debe ser segura entre hilos.
 *
 * <p>Hay como mucho <strong>8 cargas a la vez por página</strong>: el hueco se ocupa antes de llamar a
 * {@link #load} y se libera al responder. Las demás esperan mientras la cola avance; si pasan 30 s sin
 * que se libere ningún hueco, reciben un 503. Una carga que no retorna retiene uno de los 8.
 *
 * <p>Al navegar o recargar, también tras una caída del proceso web, la página nueva tiene sus 8 huecos.
 * Las cargas de la anterior que sigan sin retornar conservan su hilo y su memoria hasta que terminen o
 * salga el proceso.
 *
 * <p>Erid no interrumpe esos hilos ni espera por ellos al cerrar: si la ventana se cierra durante una
 * carga, su resultado se descarta y el proceso puede salir sin que termine. No usarlos para escribir
 * nada que no pueda quedarse a medias. El cuerpo se lee entero en memoria antes de responder.
 */
@FunctionalInterface
public interface AssetLoader {
  /**
   * @param path ruta absoluta ya validada por Erid (sin "..", escapes ni consulta)
   * @return vacío si no existe; el WebView recibe un 404
   */
  Optional<Asset> load(String path) throws IOException;
}

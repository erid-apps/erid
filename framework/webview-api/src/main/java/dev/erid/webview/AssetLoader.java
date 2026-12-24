package dev.erid.webview;

import java.io.IOException;
import java.util.Optional;

/**
 * <p>{@link #load} y la lectura de {@link Asset.Body} <strong>se ejecutan en un hilo virtual</strong>,
 * uno por petición: pueden bloquear sin detener la ventana. <strong>Pueden llamarse en paralelo</strong>,
 * así que la implementación debe ser segura entre hilos.
 *
 * <p>Hay como mucho <strong>8 cargas a la vez</strong>: el hueco se ocupa antes de llamar a
 * {@link #load} y se libera al responder. Una petición que espera hueco más de 30 s recibe un 503.
 * Una carga que no retorna retiene uno de los 8 huecos hasta que sale el proceso.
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

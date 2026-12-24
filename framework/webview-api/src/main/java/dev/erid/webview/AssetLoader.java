package dev.erid.webview;

import java.io.IOException;
import java.util.Optional;

/**
 * <p><strong>Se ejecuta en el hilo de la interfaz</strong>, igual que la lectura de
 * {@link Asset.Body}: mientras dura, la ventana no responde. Debe leer de memoria, del classpath o
 * de un disco local; nunca de la red.
 */
@FunctionalInterface
public interface AssetLoader {
  /**
   * @param path ruta absoluta ya validada por Erid (sin "..", escapes ni consulta)
   * @return vacío si no existe; el WebView recibe un 404
   */
  Optional<Asset> load(String path) throws IOException;
}

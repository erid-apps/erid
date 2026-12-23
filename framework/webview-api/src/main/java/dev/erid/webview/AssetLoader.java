package dev.erid.webview;

import java.io.IOException;
import java.util.Optional;

@FunctionalInterface
public interface AssetLoader {
  /**
   * @param path ruta absoluta ya validada por Erid (sin "..", escapes ni consulta)
   * @return vacío si no existe; el WebView recibe un 404
   */
  Optional<Asset> load(String path) throws IOException;
}

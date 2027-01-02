package dev.erid.webview;

import java.net.URI;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Predicate;

public record Application(
    AppId id,
    WindowConfig window,
    AssetLoader assets,
    ContentSecurity contentSecurity,
    Permissions permissions,
    Optional<URI> devServer,
    Map<String, Command> commands,
    Consumer<Window> onReady,
    Predicate<Window> onCloseRequested) {

  public Application {
    Objects.requireNonNull(permissions, "permissions");
    devServer = devServer.map(Application::devOrigin);
    commands = CommandNames.copy(commands);
  }

  /** Solo la propia máquina: la página que se cargue tendrá acceso completo al puente. */
  private static URI devOrigin(URI uri) {
    boolean local = "localhost".equals(uri.getHost()) || "127.0.0.1".equals(uri.getHost());
    boolean bare = uri.getRawUserInfo() == null && uri.getRawQuery() == null
        && uri.getRawFragment() == null
        && ("".equals(uri.getRawPath()) || "/".equals(uri.getRawPath()));
    if (!"http".equals(uri.getScheme()) || !local || !bare
        || uri.getPort() < 1 || uri.getPort() > 65535) {
      throw new IllegalArgumentException(
          "devServer debe ser http://localhost:<puerto> o http://127.0.0.1:<puerto>: " + uri);
    }
    // WebKit omite el puerto 80 en las URL, y la navegación se compara como texto.
    var port = uri.getPort() == 80 ? "" : ":" + uri.getPort();
    return URI.create("http://" + uri.getHost() + port);
  }

  public static Builder builder(String appId) {
    return new Builder(new AppId(appId));
  }

  public static final class Builder {
    private final AppId id;
    private final Map<String, Command> commands = new HashMap<>();
    private WindowConfig window;
    private AssetLoader assets;
    private ContentSecurity contentSecurity = ContentSecurity.strict();
    private Permissions permissions = Permissions.none();
    private URI devServer;
    private Consumer<Window> onReady = _ -> {};
    private Predicate<Window> onCloseRequested = _ -> true;

    private Builder(AppId id) {
      this.id = id;
    }

    public Builder window(WindowConfig window) {
      this.window = window;
      return this;
    }

    public Builder assets(AssetLoader assets) {
      this.assets = assets;
      return this;
    }

    /** Por defecto, {@link ContentSecurity#strict()}. */
    public Builder contentSecurity(ContentSecurity contentSecurity) {
      this.contentSecurity = Objects.requireNonNull(contentSecurity);
      return this;
    }

    /** Capacidades nativas para la interfaz. Por defecto, {@link Permissions#none()}. */
    public Builder permissions(Permissions permissions) {
      this.permissions = Objects.requireNonNull(permissions, "permissions");
      return this;
    }

    /**
     * Modo desarrollo: carga la interfaz desde un servidor local (Vite) en lugar de los assets.
     * Solo en JVM; en Native Image {@link Erid#run} falla. La política de contenido no se aplica a
     * ese servidor: debe enviarla él.
     */
    public Builder devServer(URI devServer) {
      this.devServer = Objects.requireNonNull(devServer);
      return this;
    }

    /**
     * @param name {@code [A-Za-z][A-Za-z0-9_.-]{0,63}}; el prefijo {@code erid:} es de Erid
     * @throws IllegalArgumentException si el nombre no es válido o está repetido
     */
    public Builder command(String name, Command command) {
      CommandNames.check(name, command);
      if (commands.putIfAbsent(name, command) != null) {
        throw new IllegalArgumentException("comando repetido: " + name);
      }
      return this;
    }

    /**
     * La interfaz cargó el SDK de Erid. Corre en el hilo de la ventana: no bloquear.
     *
     * <p>No llamar aquí a {@code System.exit}: el hilo de la ventana queda bloqueado, la salida se
     * retrasa unos 5 s y no se espera a los comandos en curso. Para cerrar, {@code window.close()}.
     */
    public Builder onReady(Consumer<Window> onReady) {
      this.onReady = onReady;
      return this;
    }

    /**
     * Devolver false impide el cierre. Corre en el hilo de la ventana: no bloquear.
     *
     * <p>No llamar aquí a {@code System.exit}: el hilo de la ventana queda bloqueado, la salida se
     * retrasa unos 5 s y no se espera a los comandos en curso. Para cerrar, devolver true.
     */
    public Builder onCloseRequested(Predicate<Window> onCloseRequested) {
      this.onCloseRequested = onCloseRequested;
      return this;
    }

    public Application build() {
      return new Application(
          id,
          window != null ? window : WindowConfig.of(id.value()),
          Objects.requireNonNull(assets, "falta assets(...)"),
          contentSecurity,
          permissions,
          Optional.ofNullable(devServer),
          commands,
          onReady,
          onCloseRequested);
    }
  }
}

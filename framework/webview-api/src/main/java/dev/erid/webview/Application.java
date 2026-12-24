package dev.erid.webview;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Predicate;

public record Application(
    AppId id,
    WindowConfig window,
    AssetLoader assets,
    ContentSecurity contentSecurity,
    Map<String, Command> commands,
    Consumer<Window> onReady,
    Predicate<Window> onCloseRequested) {

  public static Builder builder(String appId) {
    return new Builder(new AppId(appId));
  }

  public static final class Builder {
    private final AppId id;
    private final Map<String, Command> commands = new HashMap<>();
    private WindowConfig window;
    private AssetLoader assets;
    private ContentSecurity contentSecurity = ContentSecurity.strict();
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

    public Builder command(String name, Command command) {
      if (commands.putIfAbsent(name, command) != null) {
        throw new IllegalArgumentException("comando repetido: " + name);
      }
      return this;
    }

    /** La interfaz cargó el SDK de Erid. Corre en el hilo de la ventana: no bloquear. */
    public Builder onReady(Consumer<Window> onReady) {
      this.onReady = onReady;
      return this;
    }

    /** Devolver false impide el cierre. Corre en el hilo de la ventana: no bloquear. */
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
          Map.copyOf(commands),
          onReady,
          onCloseRequested);
    }
  }
}

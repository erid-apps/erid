package dev.erid.webview;

import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Capacidades concedidas a la interfaz. Por defecto, ninguna. Inmutable. */
public final class Permissions {

  private static final Permissions NONE = new Permissions(Set.of());

  private final Set<Capability> allowed;

  private Permissions(Set<Capability> allowed) {
    this.allowed = allowed;
  }

  public static Permissions none() {
    return NONE;
  }

  public Permissions allow(Capability capability) {
    Objects.requireNonNull(capability, "capability");
    return new Permissions(Stream.concat(allowed.stream(), Stream.of(capability))
        .collect(Collectors.toUnmodifiableSet()));
  }

  public boolean allows(Capability capability) {
    return allowed.contains(Objects.requireNonNull(capability, "capability"));
  }
}

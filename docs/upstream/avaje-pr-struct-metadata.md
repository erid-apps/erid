<!-- Title: -->
# Fix struct descriptors in reachability-metadata.json so native-image can parse it

GraalVM rejects the bundled `reachability-metadata.json` when building a native image, because two struct descriptors are written as JSON arrays:

```
Error: Error parsing panama foreign configuration in jar:file:.../avaje-webview-1.0-RC1.jar!/META-INF/native-image/io.avaje/avaje-webview/reachability-metadata.json:
Invalid string value "[jdouble, jdouble, jdouble, jdouble]" for element 'returnType'
```

This stopped my build on Linux, although these two descriptors are only used by the macOS code.

The change writes both as `struct(jdouble,jdouble,jdouble,jdouble)`, which matches the flat four-double layout of `ObjC.NS_RECT_LAYOUT` (the `-[NSWindow frame]` downcall and the `windowShouldZoom:toFrame:` upcall).

## What was tested

- Linux x86_64 (NixOS), GraalVM CE 25.0.2, avaje-webview 1.0-RC1: with the corrected file in place of the bundled one, `native-image` parses it. A small app then builds and runs, once the two items under "Not included" are also applied.
- **Not tested on macOS.** These two descriptors are only exercised there, so I have not verified that a macOS native image works with them.

## Not included

To run on Linux I also needed two other things, which I can send separately if useful:

- a missing downcall, `(jint, jint) -> void*`, used by `gtk_box_new`;
- `-H:+SharedArenaSupport` (experimental option), because `GtkWebView.run()` uses `Arena.ofShared()`.

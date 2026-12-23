<!-- Title: -->
# Hooks to serve app assets from a custom origin and to isolate data per application

<!-- Uses the repository's "Feature request" template. -->

**Is your feature request related to a problem? Please describe.**

I want to load a bundled frontend from a real origin without running a local HTTP server, so that ES modules, `fetch` and `localStorage` behave normally. With `html(...)` the page stays on `about:blank`.

- **Linux (tested):** this already works from outside the library. I register an `erid://` scheme through FFM on the default `WebKitWebContext` and then call `navigate(...)`, because `GtkWebView` uses `webkit_web_view_new()`. No change is needed, although it relies on that internal detail.
- **macOS (from reading the source, not run):** `initWindowAndWebView` creates the `WKWebViewConfiguration` and immediately the `WKWebView`. A `WKURLSchemeHandler` has to be set on the configuration before the view exists, and `webView.configuration` returns a copy, so there is no supported way to add one from outside.
- **Windows (from reading the source, not run):** `embedWebView2` passes null environment options, so a custom scheme cannot be registered. Serving content through `WebResourceRequested` would work after creation, but the WebView2 object is not accessible.
- **Windows, data isolation (from reading the source, not run):** the user data folder is fixed to `%APPDATA%\avaje-webview`, so every application using the library shares it. Two apps serving from the same origin would also share `localStorage`.

**Describe the solution you'd like**

Three small extension points; names and shapes are only suggestions:

1. **macOS:** a builder callback that receives the `WKWebViewConfiguration` pointer before the `WKWebView` is created.
2. **Windows:** a way to supply environment options before creation, or access to the `ICoreWebView2` pointer after it (ideally both; the second is enough for `WebResourceRequested`).
3. **Windows:** a builder option for the user data folder, for example `userDataDirectory(Path)`.

A higher-level alternative would be a portable asset handler in the builder, such as `scheme("app", request -> response)`. It is more work, and I would understand preferring the low-level hooks.

I am willing to help with a pull request. I can test on Linux only.

**Describe alternatives you've considered**

- A local HTTP server: it opens a port, which I want to avoid.
- `html(...)` with everything inlined: works, but the origin is `about:blank`.
- A fork or a separate FFM adapter: I would rather contribute here.

**Additional context**

avaje-webview 1.0-RC1 (commit e48ce16):

- https://github.com/avaje/avaje-webview/blob/e48ce165fbc63c2b3e2a0d2402638a7daf9e3ebe/avaje-webview/src/main/java/io/avaje/webview/macos/CocoaWebView.java#L999-L1045
- https://github.com/avaje/avaje-webview/blob/e48ce165fbc63c2b3e2a0d2402638a7daf9e3ebe/avaje-webview/src/main/java/io/avaje/webview/windows/Win32WebView.java#L911-L945
- https://github.com/avaje/avaje-webview/blob/e48ce165fbc63c2b3e2a0d2402638a7daf9e3ebe/avaje-webview/src/main/java/io/avaje/webview/linux/GtkWebView.java#L813

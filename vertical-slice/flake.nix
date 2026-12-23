{
  description = "Erid: vertical slice en Linux (Fase 1)";

  # Mismo nixpkgs que la PoC de TUF.
  inputs.nixpkgs.url = "github:NixOS/nixpkgs/d2459b10f99a84d4807eb2be29a0bb2ff2330323";

  outputs = { self, nixpkgs }:
    let
      system = "x86_64-linux";
      pkgs = nixpkgs.legacyPackages.${system};
      graalvm = pkgs.graalvmPackages.graalvm-ce;
      # Avaje Webview declara GTK 4, WebKitGTK 6.0 y JavaScriptCoreGTK 6.0 (PROJECT_TRUTH §3.5).
      webview = [ pkgs.gtk4 pkgs.webkitgtk_6_0 pkgs.glib ];
    in
    {
      # Tauri 2 (GTK 3 + WebKitGTK 4.1) irá en otro devShell cuando toque el benchmark.
      devShells.${system}.default = pkgs.mkShell {
        nativeBuildInputs = [
          graalvm
          (pkgs.maven.override { jdk_headless = graalvm; })
          pkgs.nodejs_22
          pkgs.pnpm
          pkgs.pkg-config
        ];
        buildInputs = webview ++ [ pkgs.zlib ];

        JAVA_HOME = "${graalvm}";
        # FFM carga las bibliotecas en tiempo de ejecución.
        LD_LIBRARY_PATH = pkgs.lib.makeLibraryPath webview;
      };
    };
}

{
  description = "Erid: referencia Tauri 2 para el benchmark del vertical slice";

  # Mismo nixpkgs que el vertical slice.
  inputs.nixpkgs.url = "github:NixOS/nixpkgs/d2459b10f99a84d4807eb2be29a0bb2ff2330323";

  outputs = { self, nixpkgs }:
    let
      system = "x86_64-linux";
      pkgs = nixpkgs.legacyPackages.${system};
    in
    {
      # Tauri 2 en Linux usa GTK 3 + WebKitGTK 4.1 + libsoup 3; D-Bus lo pide su característica por defecto.
      devShells.${system}.default = pkgs.mkShell {
        nativeBuildInputs = [ pkgs.cargo pkgs.rustc pkgs.pkg-config ];
        buildInputs = [ pkgs.gtk3 pkgs.webkitgtk_4_1 pkgs.libsoup_3 pkgs.glib pkgs.dbus ];
      };
    };
}

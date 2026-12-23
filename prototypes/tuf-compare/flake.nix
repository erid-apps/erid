{
  description = "PoC experimental: comparativa TUF Go/Rust";

  inputs.nixpkgs.url = "github:NixOS/nixpkgs/d2459b10f99a84d4807eb2be29a0bb2ff2330323";

  outputs = { self, nixpkgs }:
    let
      system = "x86_64-linux";
      pkgs = nixpkgs.legacyPackages.${system};
    in {
      devShells.${system}.default = pkgs.mkShell {
        packages = [
          pkgs.go_1_27
          pkgs.rustc
          pkgs.cargo
          (pkgs.python3.withPackages (p: [ p.tuf p.securesystemslib p.cryptography ]))
          pkgs.time
          pkgs.zstd
          pkgs.hyperfine
        ];
      };
    };
}

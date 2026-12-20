{ packages ? import <nixpkgs> {} }:
let
  baseShell = import ../../shells/shell.nix { inherit packages; };
in
packages.mkShell {
  inherit (baseShell) pure;
  buildInputs = baseShell.buildInputs ++ (with packages; [
    jdk21
    scala_3
    sbt
    z3
    cvc5
    metals
    scala-cli
  ]);
  shellHook = ''
    ${baseShell.shellHook}
    echo "Scala development environment activated"
    echo "  - Scala: $(scala -version 2>&1 | head -n 1)"
    echo "  - sbt: $(sbt --version | head -n 1)"
    echo "  - Metals: $(metals --version 2>&1 | head -n 1)"
    echo "  - Scala CLI: $(scala-cli --version 2>&1 | head -n 1)"
    echo "  - z3: $(z3 --version)"
    echo "  - cvc5: $(cvc5 --version 2>&1 | head -n 1)"
  '';
}

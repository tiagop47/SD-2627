#!/bin/sh
# Compila o servidor, o cliente, a consola RMI, as demonstracoes e o verificador.
# Correr a partir de qualquer pasta: sh compilar.sh
set -e
cd "$(dirname "$0")"
javac --release 17 -encoding UTF-8 -d out -sourcepath src src/tp/sd2627/servidor/Servidor.java src/tp/sd2627/cliente/Cliente.java src/tp/sd2627/admin/ConsolaAdmin.java src/tp/sd2627/demo/Demonstracao.java
javac --release 17 -encoding UTF-8 -d conformidade conformidade/Conformidade.java
echo "Compilado em out/ e conformidade/."

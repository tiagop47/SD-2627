@echo off
rem Compila o servidor, o cliente, a consola RMI, as demonstracoes e o verificador.
rem Correr a partir de qualquer pasta: compilar.bat
cd /d "%~dp0"
javac --release 17 -encoding UTF-8 -d out -sourcepath src src/tp/sd2627/servidor/Servidor.java src/tp/sd2627/cliente/Cliente.java src/tp/sd2627/admin/ConsolaAdmin.java src/tp/sd2627/demo/Demonstracao.java || exit /b 1
javac --release 17 -encoding UTF-8 -d conformidade conformidade/Conformidade.java || exit /b 1
echo Compilado em out/ e conformidade/.

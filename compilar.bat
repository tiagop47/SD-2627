@echo off
rem Compila o projeto para a pasta out (Java 17, so biblioteca padrao).
rem Uso, na raiz do projeto:  .\compilar.bat
rem Equivale ao comando da secao 1 do README.

cd /d "%~dp0"

rem Apaga a compilacao anterior, para nao ficarem .class de ficheiros que ja nao existem.
if exist out rmdir /s /q out

rem Lista todos os .java de src num ficheiro e passa-o ao javac (@ficheiro).
rem Cada caminho vai entre aspas e com / em vez de \, para funcionar em pastas com espacos.
setlocal enabledelayedexpansion
(for /r src %%f in (*.java) do (
    set "caminho=%%f"
    echo "!caminho:\=/!"
)) > fontes.txt
javac --release 17 -encoding UTF-8 -d out @fontes.txt
set RESULTADO=%ERRORLEVEL%
del fontes.txt

if %RESULTADO% neq 0 (
    echo.
    echo Compilacao FALHOU.
    exit /b %RESULTADO%
)
echo Compilado para a pasta out.

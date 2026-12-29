@echo off
chcp 65001 >nul
title Kavika Estoque
cd /d "%~dp0"

rem ---------------------------------------------------------------
rem  Inicia o MySQL (se necessario) e o sistema Kavika Estoque.
rem  Configuracao opcional por variaveis de ambiente:
rem    KAVIKA_DB_HOST, KAVIKA_DB_PORT, KAVIKA_DB_NAME,
rem    KAVIKA_DB_USER, KAVIKA_DB_PASSWORD, KAVIKA_PORT, KAVIKA_DATA_DIR
rem ---------------------------------------------------------------

where java >nul 2>nul
if errorlevel 1 (
    echo [ERRO] Java nao encontrado. Instale o Java 21 ^(JRE ou JDK^) e tente novamente.
    pause
    exit /b 1
)

set "JAR=kavika-estoque.jar"
if not exist "%JAR%" set "JAR=target\kavika-estoque.jar"
if not exist "%JAR%" (
    echo [ERRO] kavika-estoque.jar nao encontrado. Gere com: mvnw.cmd clean package
    pause
    exit /b 1
)

echo Iniciando o Kavika Estoque ^(o MySQL local do XAMPP sobe automaticamente, se necessario^)...
echo Feche esta janela para encerrar o sistema ^(os dados ficam salvos^).
java -jar "%JAR%"
if errorlevel 1 pause

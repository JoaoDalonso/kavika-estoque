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

netstat -an | findstr /R /C:":3306 .*:0 " >nul
if not errorlevel 1 goto mysql_ok

if exist "C:\xampp\mysql\bin\mysqld.exe" (
    echo Iniciando o MySQL do XAMPP...
    start "MySQL Kavika" /min "C:\xampp\mysql\bin\mysqld.exe" --defaults-file="C:\xampp\mysql\bin\my.ini" --standalone --console
    for /l %%i in (1,1,40) do (
        netstat -an | findstr /R /C:":3306 .*:0 " >nul
        if not errorlevel 1 goto mysql_ok
        timeout /t 1 >nul
    )
)

echo [ERRO] O MySQL nao esta rodando na porta 3306.
echo        Inicie o MySQL ^(XAMPP / MySQL Server / docker compose up -d^) e execute este arquivo de novo.
pause
exit /b 1

:mysql_ok
echo MySQL pronto. Iniciando o Kavika Estoque...
echo Feche esta janela para encerrar o sistema ^(os dados ficam salvos^).
java -jar "%JAR%"
pause

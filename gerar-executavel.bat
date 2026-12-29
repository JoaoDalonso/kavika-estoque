@echo off
chcp 65001 >nul
setlocal
cd /d "%~dp0"

echo [1/3] Gerando o JAR da aplicacao...
call "%~dp0mvnw.cmd" -B -q -DskipTests package
if errorlevel 1 (
    echo [ERRO] Falha ao compilar o projeto.
    exit /b 1
)

echo [2/3] Compilando o executavel local KavikaEstoque.exe...
set "CSC=C:\Windows\Microsoft.NET\Framework64\v4.0.30319\csc.exe"
if not exist "%CSC%" (
    echo [ERRO] Compilador C# do Windows nao encontrado em %CSC%.
    exit /b 1
)
"%CSC%" /nologo /target:exe /optimize+ /win32icon:"executavel\kavika.ico" /out:"KavikaEstoque.exe" "executavel\KavikaLauncher.cs"
if errorlevel 1 (
    echo [ERRO] Falha ao compilar KavikaEstoque.exe.
    exit /b 1
)

set "JPACKAGE="
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\jpackage.exe" set "JPACKAGE=%JAVA_HOME%\bin\jpackage.exe"
if not defined JPACKAGE for %%I in (jpackage.exe) do set "JPACKAGE=%%~$PATH:I"
if not defined JPACKAGE for /d %%D in ("C:\Program Files\Java\jdk-*") do if exist "%%~fD\bin\jpackage.exe" set "JPACKAGE=%%~fD\bin\jpackage.exe"

if not defined JPACKAGE (
    echo [AVISO] jpackage.exe nao encontrado; apenas KavikaEstoque.exe local foi gerado.
    goto fim
)

echo [3/3] Gerando pacote portatil com Java embutido em dist\KavikaEstoque...
if exist "target\jpackage-input" rmdir /s /q "target\jpackage-input"
if exist "dist\KavikaEstoque" rmdir /s /q "dist\KavikaEstoque"
mkdir "target\jpackage-input"
if not exist "dist" mkdir "dist"
copy /y "target\kavika-estoque.jar" "target\jpackage-input\kavika-estoque.jar" >nul

"%JPACKAGE%" ^
  --type app-image ^
  --name KavikaEstoque ^
  --app-version 1.0.0 ^
  --vendor Kavika ^
  --input "target\jpackage-input" ^
  --main-jar kavika-estoque.jar ^
  --dest "dist" ^
  --icon "executavel\kavika.ico" ^
  --win-console

set "ERR=%errorlevel%"
rmdir /s /q "target\jpackage-input"
if not "%ERR%"=="0" (
    echo [ERRO] Falha ao gerar o pacote portatil com jpackage.
    exit /b 1
)

:fim
echo.
echo Concluido!
echo  - Executavel local (usa o Java da maquina): KavikaEstoque.exe
if exist "dist\KavikaEstoque\KavikaEstoque.exe" (
    echo  - Executavel portatil ^(Java embutido^):    dist\KavikaEstoque\KavikaEstoque.exe
)
endlocal

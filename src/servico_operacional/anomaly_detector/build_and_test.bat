@echo off
REM Script de compilação e teste do componente ProductionAnomalyDectector (Windows Batch)
setlocal enabledelayedexpansion

echo ========================================================
echo  Compilacao e Execucao de Testes - ProductionAnomalyDectector
echo ========================================================

set SCRIPT_DIR=%~dp0
set BIN_DIR=%SCRIPT_DIR%bin
set LIB_DIR=%SCRIPT_DIR%lib
set CLASSPATH=%BIN_DIR%;%LIB_DIR%\*

if not exist "%BIN_DIR%" mkdir "%BIN_DIR%"

echo Compilando fontes Java...
dir /s /b "%SCRIPT_DIR%src\main\java\*.java" > "%BIN_DIR%\sources.txt"
dir /s /b "%SCRIPT_DIR%src\test\java\*.java" >> "%BIN_DIR%\sources.txt"

javac -cp "%CLASSPATH%" -d "%BIN_DIR%" @"%BIN_DIR%\sources.txt"
if errorlevel 1 (
    echo [ERRO] Falha na compilacao!
    exit /b 1
)

echo [OK] Compilacao bem-sucedida!
echo.
echo Executando AnomalyDetectorTestSuite...
java -cp "%CLASSPATH%" pt.ulisboa.bairrosolar.anomaly_detector.AnomalyDetectorTestSuite
if errorlevel 1 (
    echo [ERRO] Os testes falharam!
    exit /b 1
)

echo.
echo [SUCESSO] Todos os testes passaram!
exit /b 0

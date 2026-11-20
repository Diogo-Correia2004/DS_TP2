# Script de compilação e execução de testes em PowerShell
$scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$binDir = Join-Path $scriptDir "bin"
$libDir = Join-Path $scriptDir "lib"
$classpath = "$binDir;$libDir\*"

if (-not (Test-Path $binDir)) {
    New-Item -ItemType Directory -Path $binDir | Out-Null
}

Write-Host "--- A compilar classes do ProductionAnomalyDectector ---" -ForegroundColor Cyan
$sources = Get-ChildItem -Path (Join-Path $scriptDir "src") -Recurse -Filter "*.java" | Select-Object -ExpandProperty FullName

javac -cp $classpath -d $binDir $sources
if ($LASTEXITCODE -ne 0) {
    Write-Host "[ERRO] Falha na compilação!" -ForegroundColor Red
    exit 1
}

Write-Host "[OK] Compilação terminada com sucesso!" -ForegroundColor Green
Write-Host "--- A executar AnomalyDetectorTestSuite ---" -ForegroundColor Cyan

java -cp $classpath pt.ulisboa.bairrosolar.anomaly_detector.AnomalyDetectorTestSuite
if ($LASTEXITCODE -ne 0) {
    Write-Host "[ERRO] Falhas nos testes!" -ForegroundColor Red
    exit 1
}

Write-Host "[SUCESSO] 100% dos testes validados!" -ForegroundColor Green

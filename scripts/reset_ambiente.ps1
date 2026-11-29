# Script de Limpeza Completa (Factory Reset) do Bairro Solar
# Pára o broker RabbitMQ, apaga os volumes e limpa as bases de dados SQLite locais.

Write-Host "====================================================" -ForegroundColor Cyan
Write-Host "   A REINICIAR AMBIENTE DO BAIRRO SOLAR (RESET)     " -ForegroundColor Cyan
Write-Host "====================================================" -ForegroundColor Cyan

# 1. Parar e remover contentor do broker e volumes (esvazia as filas do RabbitMQ)
Write-Host "`n[1/3] A parar broker RabbitMQ e a esvaziar filas..." -ForegroundColor Yellow
docker compose down -v

# 2. Apagar bases de dados SQLite locais
Write-Host "`n[2/3] A apagar ficheiros de base de dados SQLite..." -ForegroundColor Yellow
Remove-Item -Path "src/servico_operacional/data/*.db*" -Force -ErrorAction SilentlyContinue
Remove-Item -Path "src/servico_triagem/data/*.db*" -Force -ErrorAction SilentlyContinue
Write-Host "  -> Bases de dados locais apagadas com sucesso." -ForegroundColor Gray

# 3. Arrancar o broker RabbitMQ fresco
Write-Host "`n[3/3] A iniciar broker RabbitMQ limpo..." -ForegroundColor Yellow
docker compose up -d

Write-Host "`n====================================================" -ForegroundColor Green
Write-Host "   SISTEMA REINICIALIZADO COMO NOVO COM SUCESSO!     " -ForegroundColor Green
Write-Host "====================================================" -ForegroundColor Green
Write-Host "`nAgora podes iniciar os serviços nos teus terminais:" -ForegroundColor White
Write-Host "  Terminal 1: java -cp `"target/classes;lib/*`" app.OperacionalApp" -ForegroundColor Cyan
Write-Host "  Terminal 2: `$env:USE_FAKE_MODEL=`"true`"; java -cp `"target/classes;lib/*`" app.TriagemApp" -ForegroundColor Cyan
Write-Host "  Terminal 3: java -cp `"target/classes;lib/*`" app.SimuladorApp" -ForegroundColor Cyan

# Script de Limpeza Completa (Factory Reset) do Bairro Solar
# Pára os contentores, limpa as bases de dados SQLite e reconstrói as imagens.
#
# NOTA: Os serviços correm em Docker sem bind mounts. As bases de dados SQLite
# ficam DENTRO dos contentores (na imagem). Para um reset limpo é OBRIGATÓRIO
# reconstruir as imagens após apagar os ficheiros .db locais.

Write-Host "====================================================" -ForegroundColor Cyan
Write-Host "   A REINICIAR AMBIENTE DO BAIRRO SOLAR (RESET)     " -ForegroundColor Cyan
Write-Host "====================================================" -ForegroundColor Cyan

# 1. Parar e remover contentores (e volumes do broker RabbitMQ)
Write-Host "`n[1/4] A parar e remover contentores e filas do RabbitMQ..." -ForegroundColor Yellow
docker compose down -v

# 2. Apagar bases de dados SQLite locais
#    (estas são copiadas para dentro da imagem durante o docker build)
Write-Host "`n[2/4] A apagar ficheiros de base de dados SQLite..." -ForegroundColor Yellow
Remove-Item -Path "src/servico_operacional/data/*.db*" -Force -ErrorAction SilentlyContinue
Remove-Item -Path "src/servico_triagem/data/*.db*" -Force -ErrorAction SilentlyContinue
Write-Host "  -> Bases de dados locais apagadas." -ForegroundColor Gray

# 3. Reconstruir as imagens Docker (para incluir as DBs limpas no interior dos contentores)
Write-Host "`n[3/4] A reconstruir imagens Docker com bases de dados limpas..." -ForegroundColor Yellow
docker compose build

# 4. Arrancar os serviços frescos
Write-Host "`n[4/4] A iniciar contentores limpos..." -ForegroundColor Yellow
docker compose up -d

Write-Host "`n====================================================" -ForegroundColor Green
Write-Host "   SISTEMA REINICIALIZADO COMO NOVO COM SUCESSO!     " -ForegroundColor Green
Write-Host "====================================================" -ForegroundColor Green
Write-Host "`nPara abrir a aplicação (dentro do Docker):" -ForegroundColor White
Write-Host "  docker compose exec -it servico-operacional java -cp `"target/classes:lib/*`" app.BairroSolarCli" -ForegroundColor Cyan

# ProductionAnomalyDectector (Serviço Operacional)

Componente do **Serviço Operacional** do sistema **Bairro Solar**, responsável pela **deteção estatística e determinística de anomalias na produção energética dos telhados fotovoltaicos** sem recorrer a inteligência artificial, em estrita conformidade com o documento [`ARCHITECTURE.md`](../../../ARCHITECTURE.md) e o enunciado prático.

---

## 1. Responsabilidades Principais

1. **Deteção Sem IA no fecho de período (US4 / Seção 3.1):**
   - Ao receber o evento `periodo.encerrado` (a cada 15 minutos), avalia a produção de cada telhado relativamente à média simples dos seus vizinhos da mesma rua com medição válida recebida.
   - **Mínimo de 3 Vizinhos:** a comparação só é realizada quando existem pelo menos 3 vizinhos da mesma rua com valores recebidos.
   - **Limiar de 40%:** é classificada e publicada anomalia quando a produção do telhado estiver **40% ou mais abaixo** da média de referência dos vizinhos ($\text{produção} \le 0.60 \times \overline{\text{vizinhos}}$).
   - **Redução generalizada da rua:** se a rua inteira tiver uma quebra coletiva ou produção insignificante (ex.: período noturno, $\le 0.05\text{ kW}$), não são geradas anomalias individuais falsas.
2. **Idempotência e Desduplicação:**
   - Evita reprocessamento de medições duplicadas reenviadas pelo Gateway ou reentregues pelo RabbitMQ através de identificadores únicos de eventos e da restrição `UNIQUE (telhado_id, periodo_id, atrasada)`.
3. **Tratamento de Medições Atrasadas:**
   - Medições de produção que cheguem após o encerramento do respetivo período são persistidas na base de dados SQLite com a flag `atrasada = 1` para auditoria, sem alterar saldos nem gerar falsas anomalias em períodos já fechados.
4. **Publicação de Eventos no Broker:**
   - Publica o evento `producao.anomala` no RabbitMQ com Publisher Confirms e persistência, para consumo assíncrono pelo Serviço de Triagem.

---

## 2. Eventos Subscritos e Publicados

### Eventos Subscritos

| Evento | Produtor | Routing Key | Payload |
|---|---|---|---|
| `producao.medida` | Simulador do Bairro | `producao.medida` | `{"telhado_id": "...", "rua_id": "...", "periodo_id": "...", "valor_kw": float}` |
| `periodo.encerrado` | Simulador do Bairro | `periodo.encerrado` | `{"periodo_id": "...", "timestamp": "..."}` |

### Eventos Publicados

| Evento | Consumidor | Routing Key | Payload |
|---|---|---|---|
| `producao.anomala` | Classificador de Anomalias (Serviço de Triagem) | `producao.anomala` | `{"telhado_id": "...", "rua_id": "...", "periodo_id": "...", "producao_telhado_kw": float, "media_vizinhos_kw": float}` |

---

## 3. Estrutura de Diretórios do Componente

```text
anomaly_detector/
├── pom.xml                                       # Configuração Maven para Java 21
├── README.md                                     # Documentação técnica do componente
├── build_and_test.ps1                            # Script PowerShell de build e testes
├── build_and_test.bat                            # Script Batch de build e testes
├── lib/                                          # Bibliotecas locais (amqp-client, sqlite-jdbc, slf4j)
├── bin/                                          # Binários compilados
└── src/
    ├── main/
    │   ├── resources/
    │   │   └── schema.sql                        # DDL das tabelas SQLite
    │   └── java/pt/ulisboa/bairrosolar/anomaly_detector/
    │       ├── ProductionAnomalyDectector.java   # Fachada pública do componente
    │       ├── ProductionAnomalyDetector.java    # Alias convencional (Dectector / Detector)
    │       ├── AnomalyDetectorMain.java          # Entry point executável (CLI / Container)
    │       ├── config/
    │       │   └── AnomalyDetectorConfig.java    # Variáveis de ambiente e portas
    │       ├── domain/
    │       │   ├── AnomalyThresholdPolicy.java   # Regra matemática: 40%, 3 vizinhos, rua inteira
    │       │   ├── AnomalyEvaluationResult.java  # DTO do diagnóstico da avaliação
    │       │   └── MedicaoProducao.java          # Entidade de medição de produção
    │       ├── events/
    │       │   ├── ProducaoMedidaEvent.java      # DTO do evento producao.medida
    │       │   ├── PeriodoEncerradoEvent.java    # DTO do evento periodo.encerrado
    │       │   └── ProducaoAnomalaEvent.java     # DTO do evento producao.anomala
    │       ├── service/
    │       │   └── AnomalyDetectionService.java  # Serviço de negócio e orquestração
    │       ├── persistence/
    │       │   ├── AnomalyDetectorRepository.java       # Interface de persistência
    │       │   ├── SqliteAnomalyDetectorRepository.java # Implementação JDBC SQLite
    │       │   └── InMemoryAnomalyDetectorRepository.java # Implementação em memória
    │       ├── messaging/
    │       │   ├── EventPublisher.java           # Interface de publicação
    │       │   ├── CapturingEventPublisher.java  # Publicador em memória para testes
    │       │   ├── RabbitMqEventPublisher.java   # Publicador AMQP com Publisher Confirms
    │       │   └── RabbitMqAnomalyListener.java  # Consumidor AMQP com Manual Ack
    │       └── util/
    │           └── SimpleJson.java               # Parser/gerador JSON nativo e robusto
    └── test/
        └── java/pt/ulisboa/bairrosolar/anomaly_detector/
            ├── AnomalyDetectorTestSuite.java     # Runner global de todas as suites
            ├── ProductionAnomalyDectectorTest.java # Testes completos das regras e fluxos
            ├── AnomalyThresholdPolicyTest.java   # Testes unitários de limiares
            ├── SqliteRepositoryIntegrationTest.java # Testes de integração real SQLite
            └── SimpleJsonTest.java               # Testes de serialização JSON
```

---

## 4. Como Compilar e Testar

### Opção 1: Usando o Script PowerShell
```powershell
cd src\servico_operacional\anomaly_detector
.\build_and_test.ps1
```

### Opção 2: Usando o Script Batch
```cmd
cd src\servico_operacional\anomaly_detector
build_and_test.bat
```

### Opção 3: Usando Maven
```bash
mvn clean test
```

---

## 5. Variáveis de Ambiente Suportadas

| Variável | Valor por Omissão | Descrição |
|---|---|---|
| `RABBITMQ_HOST` | `localhost` | Endereço do broker RabbitMQ |
| `RABBITMQ_PORT` | `5672` | Porto AMQP |
| `RABBITMQ_USER` | `guest` | Utilizador do RabbitMQ |
| `RABBITMQ_PASSWORD` | `guest` | Palavra-passe do RabbitMQ |
| `RABBITMQ_EXCHANGE` | `bairro_solar.topic` | Nome do Exchange de tipo topic |
| `RABBITMQ_QUEUE` | `servico_operacional.anomaly_detector` | Nome da fila durável do componente |
| `SQLITE_DB_PATH` | `bairro_operacional.db` | Caminho do ficheiro SQLite local |
| `ANOMALY_MIN_NEIGHBORS` | `3` | Número mínimo de vizinhos com medição |
| `ANOMALY_DROP_PERCENTAGE`| `0.40` | Percentagem mínima de quebra (40%) |

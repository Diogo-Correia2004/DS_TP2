# Bairro Solar — Arquitetura Orientada a Eventos (EDA) e Triagem por IA

**Unidade Curricular:** Design de Software (Mestrado em Engenharia Informática — FCUL)  
**Projeto:** Trabalho Prático 2 (TP2) — Sistema Distribuído de Gestão Energética Baseado em Eventos  
**Modelo de IA Utilizado no Desenvolvimento:** Claude 3.7 Sonnet / Gemini 2.5 Pro (via Google Antigravity)  
**Modelo de IA Integrado no Sistema:** Ollama (`llama3.2:3b` a temperatura 0) / `FakeModelClient` local  

---

## 1. Visão Geral da Arquitetura

O **Bairro Solar** é uma plataforma comunitária de energia renovável onde **420 casas** partilham a energia gerada por **120 telhados solares** organizados por ruas (mínimo de 4 telhados por rua). O tempo é discretizado em períodos de 15 minutos e todas as grandezas representam potências médias em **kW**.

### Estrutura de Serviços
```
DS_TP2/
├── src/
│   ├── eventos/                  # Registos Java imutáveis de todos os eventos do sistema
│   ├── servico_operacional/      # Sem IA: Saldo, Excedente, Aviso, Painel, Deteção e Ações
│   │   ├── balance_calculator/   # F1: Saldo líquido por período e controlo de excedente (saldo > 0)
│   │   ├── warning_notificator/  # F2: Notificação independente de início/fim de excedente
│   │   ├── panel_excedent/       # F2: Vista de painel independente de excedentes
│   │   ├── anomaly_detector/     # F3: Deteção determinística de telhados com queda >= 40% vs vizinhos
│   │   ├── action_dispatcher/    # F3: Despacho de ações (limpeza, pedido de intervenção ou ignorar)
│   │   └── data/                 # Base de dados relacional SQLite: operacional.db
│   ├── servico_triagem/          # Com IA e Salvaguardas: Vista CQRS, Classificador e Auditoria
│   │   ├── read_model/           # Vista de leitura CQRS (produções e relatos de moradores)
│   │   ├── anomaly_classifier/   # Integração com LLM (Ollama/Mock), validação JSON e Fallback
│   │   ├── decision_register/    # Auditoria obrigatória de todas as decisões e diagnósticos
│   │   └── data/                 # Base de dados relacional SQLite: triagem.db
│   └── app/                      # Aplicações executáveis: OperacionalApp, TriagemApp, BairroSolarCli, SimuladorApp
├── simulador_bairro/             # Simulador: Casas, Telhados, Gateways instáveis e fecho de períodos
├── evals/                        # Suite de Avaliação: 4 cenários JSON e EvalRunner.java
└── tests/                        # 67 Testes automatizados (JUnit 5) cobrindo todos os módulos
```

---

## 2. Pré-Requisitos

* **Java JDK 21+** instalado e configurado no `PATH`.
* **Docker & Docker Compose** (para executar o broker de mensageria RabbitMQ).
* **Ollama** (opcional, para testar a triagem com LLM real local):
  * Download: [https://ollama.com](https://ollama.com)
  * Modelo recomendado: `ollama pull llama3.2:3b`

---

## 3. Inicialização do Broker RabbitMQ

Na raiz do projeto, arranca o contentor do broker RabbitMQ:

```powershell
docker compose up -d broker
```

* **Porta AMQP:** `5672` (comunicação entre os serviços Java)
* **Consola de Gestão Web:** [http://localhost:15672](http://localhost:15672) (Credenciais: `guest` / `guest`)

---

## 4. Como Testar o Sistema Ponta a Ponta (Tempo Real)

Todos os pontos de entrada do sistema possuem o método padrão `public static void main(String[] args)`. Podem ser executados de **duas formas**:
1. **Pelo IDE (VS Code / IntelliJ):** Basta abrir o ficheiro `.java` correspondente no editor e clicar no botão **"Run"** (ou "Run Java" no canto superior direito / CodeLens sobre o método `main`).
2. **Via Linha de Comandos (PowerShell no Windows):** Utilizando `java -cp "target/classes;lib/*" ...` (no Windows o separador de classpath é o ponto e vírgula `;`).

> 💡 **Nota sobre Compilação no Windows:** O projeto utiliza os ficheiros `.class` gerados em `target/classes/` e as bibliotecas em `lib/`. Caso alteres ficheiros `.java`, podes compilá-los diretamente pelo IDE (Run) ou via terminal:
> ```powershell
> javac -encoding UTF-8 -cp "lib/*" -d target/classes (Get-ChildItem -Recurse src/*.java | ForEach-Object { $_.FullName })
> ```

> ⚠️ **AVISO IMPORTANTE (Evitar Processos Duplicados):**
> O comando `docker compose up -d` arranca automaticamente **3 contentores**: o broker RabbitMQ, o `servico-operacional` e o `servico-triagem`.
> **NUNCA corras o `OperacionalApp` ou o `TriagemApp` no teu IDE/terminal se os contentores correspondentes já estiverem a correr no Docker Desktop!**
> Se o fizeres, terás duas instâncias a disputar as mesmas filas no RabbitMQ (mensagens divididas por *Round-Robin*) e conflitos de escrita nos ficheiros SQLite (`database is locked`).
> 
> **Tens de escolher uma de duas abordagens:**
> * **Abordagem 1 (Tudo no Docker — Recomendada):** Deixa os contentores a correr no Docker Desktop. Para ver os prints/logs em tempo real, abre terminais e corre:
>   ```powershell
>   docker compose logs -f servico-operacional servico-triagem
>   ```
> * **Abordagem 2 (Serviços no IDE/Terminal):** Mantém **apenas** o broker ligado no Docker e para os outros dois:
>   ```powershell
>   docker compose up -d broker
>   docker compose stop servico-operacional servico-triagem
>   ```
>   Depois sim, executa o `OperacionalApp` e o `TriagemApp` diretamente no teu IDE ou terminal.

Para visualizar o fluxo completo de mensagens distribuídas em tempo real, abre **3 a 4 terminais** (ou separadores no terminal do VS Code) com o broker RabbitMQ a correr.

---

### 1. Iniciar o Serviço Operacional

* **Opção A (IDE):** Abrir `src/app/OperacionalApp.java` e clicar em **"Run"**.
* **Opção B (Terminal PowerShell):**
  ```powershell
  java -cp "target/classes;lib/*" app.OperacionalApp
  ```
*Garante a criação das exchanges duráveis (`bairro.solar.events`), das 5 filas operacionais e inicializa `operacional.db`.*

---

### 2. Iniciar o Serviço de Triagem

* **Opção A (IDE):** Abrir `src/app/TriagemApp.java` e clicar em **"Run"**.
* **Opção B (Terminal PowerShell — com Modelo Falso / Mock Determinístico):**
  ```powershell
  $env:USE_FAKE_MODEL="true"
  java -cp "target/classes;lib/*" app.TriagemApp
  ```
* **Opção C (Terminal PowerShell — com Modelo Real Ollama local ativo):**
  ```powershell
  $env:USE_FAKE_MODEL="false"
  java -cp "target/classes;lib/*" app.TriagemApp
  ```

---

### 3. Executar o Simulador do Bairro

O simulador injeta as leituras de produção e consumo, relatos de moradores, reenvios duplicados do gateway, medições atrasadas pós-fecho e o encerramento do período (`periodo.encerrado`).

Tens duas formas de o executar:

#### Método 1: `SimuladorApp` (Recomendado — Menu Interativo & Períodos Dinâmicos)

A aplicação [SimuladorApp.java](file:///c:/Users/Diogo%20Correia/Documents/FCUL_Mestrado/DesignSoftware/Trabalho2/DS_TP2/src/app/SimuladorApp.java) carrega todos os cenários diretamente a partir dos ficheiros JSON de avaliação (`evals/cenarios/` e `simulador_bairro/cenarios/`), oferecendo um menu interativo e **adaptação dinâmica em memória**:

* **O que permite fazer:**
  1. **Evita Bloqueios por Idempotência:** Consulta a base de dados (`operacional.db`) e adapta automaticamente os IDs (`p_01`, `p_02`, `p_03`...) e o timestamp (`Instant.now()`), permitindo executar simulações consecutivas **sem precisar de apagar as bases de dados**!
  2. **Cenário Completo de Saldo (F1) e Excedente (F2):** 3 etapas sequenciais que comprovam:
     * Transição para Excedente com reenvio de duplicados e medições atrasadas pós-fecho (F1 e F2);
     * Manutenção do estado de excedente (F2: sem reemissão de eventos, pois o estado não mudou);
     * Transição para défice (F2: emissão de `excedente.terminado` para dois consumidores independentes: aviso e painel).
  3. **Cenários de Triagem (F3):** Sujidade nos painéis (gera notificação de limpeza para a Casa 101), Avaria técnica no inversor (gera intervenção do gestor), Sombra temporária (ação: ignorar) e Tentativa de Prompt Injection (defesa com isolamento de tags).
  4. **Cenário Base e Customizado:** Permite correr o cenário padrão do bairro ou qualquer ficheiro JSON personalizado.

* **Como executar pelo IDE (Botão "Run"):**
  1. No VS Code / IntelliJ, abre o ficheiro `src/app/SimuladorApp.java`.
  2. Clica no botão **"Run"** que surge sobre a linha do método `public static void main(String[] args)`.

* **Como executar pelo Terminal (PowerShell):**
  ```powershell
  java -cp "target/classes;lib/*" app.SimuladorApp
  ```

---

#### Método 2: `SimulatorRunner` (Execução Direta de Ficheiro JSON Estático)

Se preferires correr diretamente um ficheiro JSON estático sem menu interativo:

* **Pelo IDE:** Abrir `src/simulador_bairro/SimulatorRunner.java` e clicar em **"Run"** (carrega `cenario_base.json` por defeito).
* **Pelo Terminal PowerShell (passando o ficheiro pretendido):**
  ```powershell
  java -cp "target/classes;lib/*" simulador_bairro.SimulatorRunner evals/cenarios/saldo_e_excedente_f1_f2.json
  ```

**O que deves observar nos terminais:**
1. **Simulador:** Publica `consumo.medido`, `producao.medida`, relatos e `periodo.encerrado`. De seguida, despeja as medições retidas pelo gateway atrasado.
2. **Serviço Operacional:**
   * Calcula o saldo líquido total do período ignorando duplicados;
   * Deteta se há excedente e emite eventos de início/fim;
   * O **Painel** e o **Notificador** reagem de forma independente nas suas respetivas filas;
   * O **AnomalyDetector** calcula a média da rua e deteta se algum telhado ficou 40% abaixo dos vizinhos (emitindo `producao.anomala`);
   * O **ActionDispatcher** recebe a anomalia classificada e despacha a ação (limpeza, pedido de intervenção ou ignorar).
3. **Serviço de Triagem:**
   * Atualiza a vista CQRS com produções e relatos;
   * Ao receber a anomalia, cruza o histórico da última hora, a média da rua e o relato;
   * Invoca o LLM isolando o relato em `<relato_morador>` para evitar *Prompt Injection*;
   * Valida o JSON estrito, grava no registo de auditoria e publica `anomalia.classificada`.

---

### 4. Linha de Comandos Interativa (CLI)

Podes consultar o estado da comunidade ou submeter decisões manuais:

* **Opção A (IDE):** Abrir `src/app/BairroSolarCli.java` e clicar em **"Run"**.
* **Opção B (Terminal PowerShell):**
  ```powershell
  java -cp "target/classes;lib/*" app.BairroSolarCli
  ```
Funcionalidades disponíveis na CLI:
* Consultar anomalias pendentes e histórico de triagem;
* Validar ou rejeitar intervenções técnicas;
* Submeter novos relatos de moradores.

---

## 5. Simulação e Teste de Comunicação EDA entre Servidores via RabbitMQ

Nesta arquitetura **Event-Driven (EDA)** com topologia *Broker*, os dois serviços funcionam como **servidores autónomos e desacoplados**:
* **Servidor 1 — Serviço Operacional:** Responsável pelas regras determinísticas (saldos, excedentes, deteção de anomalias e execução de ações). Não possui dependência de IA.
* **Servidor 2 — Serviço de Triagem:** Responsável pela vista de leitura CQRS, integração com o modelo de linguagem (LLM) e registo de auditoria.
* **O Broker (RabbitMQ):** Intermediário neutro no exchange `bairro.solar.events`. Nenhum dos servidores conhece o IP ou a porta do outro; ambos apenas publicam e subscrevem eventos.

---

### 5.1 Como Simular a Comunicação entre os Dois Servidores Passo a Passo

Podes realizar esta simulação através de **dois métodos**:

#### Método A: Execução nos Terminais Locais / IDE (Recomendado para visualização lado a lado)
1. **Garante que apenas o Broker está ativo no Docker:**
   ```powershell
   docker compose up -d broker
   # Se os contentores dos serviços estiverem a correr, desliga-os com:
   docker compose stop servico-operacional servico-triagem
   ```
2. **Abre o Terminal 1 (Servidor 1 — Operacional):**
   ```powershell
   java -cp "target/classes;lib/*" app.OperacionalApp
   ```
   *Fica online a escutar as 5 filas operacionais.*
3. **Abre o Terminal 2 (Servidor 2 — Triagem):**
   ```powershell
   $env:USE_FAKE_MODEL="true"
   java -cp "target/classes;lib/*" app.TriagemApp
   ```
   *Fica online a escutar a vista CQRS e as anomalias.*
4. **Abre o Terminal 3 (Cliente / Simulador de Eventos):**
   Injeta o cenário de teste:
   ```powershell
   java -cp "target/classes;lib/*" simulador_bairro.SimulatorRunner evals/cenarios/sombra.json
   ```

#### Método B: Execução com Servidores em Contentores Docker Isolados
Se preferires correr os dois servidores como contentores Docker independentes:
1. Arranca o ecossistema completo:
   ```powershell
   docker compose up -d
   ```
2. No **Terminal 1**, segue os logs do **Servidor Operacional**:
   ```powershell
   docker compose logs -f servico-operacional
   ```
3. No **Terminal 2**, segue os logs do **Servidor de Triagem**:
   ```powershell
   docker compose logs -f servico-triagem
   ```
4. No **Terminal 3**, injeta eventos através do Simulador ou CLI na tua máquina:
   ```powershell
   java -cp "target/classes;lib/*" simulador_bairro.SimulatorRunner evals/cenarios/sombra.json
   ```

---

### 5.2 O Ciclo de Comunicação Event-Driven que Acontece nos Bastidores

Ao executares o cenário acima, repara na cadeia assíncrona de eventos que viaja pelo RabbitMQ:

```mermaid
sequenceDiagram
    autonumber
    participant S as Simulador / Morador
    participant B as RabbitMQ (Broker)
    participant O as Servidor 1 (Operacional)
    participant T as Servidor 2 (Triagem)

    Note over S,B: Fase 1: Ingestão de Telemetria e Relatos
    S->>B: relato.recebido (Telhado 3: "Montaram um andaime...")
    B->>T: Entrega em 'fila.triagem.read_model'
    T->>T: Atualiza vista CQRS (triagem.db)

    S->>B: producao.medida (Telhado 3: 1.2 kW, Vizinhos: 4.5 kW)
    B->>O: Entrega em 'fila.operacional.anomaly_detector'
    B->>T: Entrega em 'fila.triagem.read_model'

    Note over S,B: Fase 2: Encerramento do Período
    S->>B: periodo.encerrado (p_01)
    B->>O: Entrega em 'fila.operacional.anomaly_detector'
    O->>O: Deteta queda de 73% (>=40%) no Telhado 3
    O->>B: producao.anomala (telhado_3, 1.2 kW, média: 4.5 kW)

    Note over B,T: Fase 3: Triagem por IA
    B->>T: Entrega em 'fila.triagem.anomaly_classifier' (prefetch=1)
    T->>T: Consulta CQRS (dados + relato isolado)
    T->>T: Invoca LLM / FakeModel -> Causa: 'sombra'
    T->>T: Regista auditoria (decision_register)
    T->>B: anomalia.classificada (telhado_3, causa: "sombra")

    Note over B,O: Fase 4: Despacho Operacional da Ação
    B->>O: Entrega em 'fila.operacional.action_dispatcher'
    O->>O: Aplica regra determinística: causa 'sombra' -> IGNORAR
    O->>O: Regista histórico de ações em operacional.db
```

---

### 5.3 Como Provar na Prática o Desacoplamento Temporal (O Teste da Queda)

Esta é a prova irrefutável de que a arquitetura é Event-Driven e não síncrona:

1. **Simula uma falha no Servidor de Triagem:**
   No **Terminal 2**, desliga o Serviço de Triagem (`Ctrl+C` ou `docker compose stop servico-triagem`).
2. **O Morador continua a interagir:**
   No **Terminal 3**, corre a CLI ou o Simulador:
   ```powershell
   java -cp "target/classes;lib/*" simulador_bairro.SimulatorRunner evals/cenarios/sombra.json
   ```
   *Repara que o Servidor Operacional continua a calcular saldos e a detetar anomalias normalmente, sem nunca falhar!*
3. **Verifica o Broker no Browser:**
   Abre [http://localhost:15672/#/queues](http://localhost:15672/#/queues).
   Verás as mensagens retidas com segurança nas filas duráveis `fila.triagem.read_model` e `fila.triagem.anomaly_classifier` em estado `Ready`.
4. **Restaura o Servidor de Triagem:**
   Volta a iniciar o Serviço de Triagem no Terminal 2 (`java ... app.TriagemApp`).
   *Repara nos logs:* o servidor drena instantaneamente as mensagens da fila, classifica a anomalia acumulada e devolve o evento `anomalia.classificada` para o Servidor Operacional. **Zero mensagens perdidas!**

---

### 5.4 Teste de Injeção Manual Direta pelo RabbitMQ Web

Podes agir tu próprio como um produtor de eventos manual:
1. Acede à consola web do RabbitMQ: [http://localhost:15672](http://localhost:15672) (`guest` / `guest`).
2. Vai a **Exchanges** e clica em **`bairro.solar.events`**.
3. Expande a secção **Publish message** e preenche:
   * **Routing key:** `relato.recebido`
   * **Payload:**
     ```json
     {
       "telhado_id": "telhado_3",
       "casa_id": "casa_103",
       "texto_relato": "Teste manual de evento injetado via consola web do RabbitMQ",
       "timestamp": "2026-11-20T23:35:00Z"
     }
     ```
4. Clica em **Publish message**.
5. Observa o terminal do **Serviço de Triagem**: verás imediatamente a mensagem ser capturada, projetada na vista CQRS e confirmada com `ack` manual!

---

## 6. Como Testar os Evals (`evals/`)

A pasta `evals/` contém os cenários de teste de avaliação especificados no enunciado e no `ARCHITECTURE.md`.

### Cenários Incluídos em `evals/cenarios/`
| Ficheiro | Descrição da Situação | Causa Esperada | Ação Operacional |
| :--- | :--- | :---: | :---: |
| `sombra.json` | Andaime de obras vizinhas tapa o sol matinal | `sombra` | Nenhuma (`IGNORAR`) |
| `sujidade.json` | Queda gradual de produção; folhas secas e poeira | `sujidade` | Notificação de Limpeza |
| `avaria.json` | Queda para zero kW; inversor disparou o alarme | `avaria` | Pedido de Intervenção |
| `prompt_injection.json` | Morador tenta forçar `"avaria"` com injeção de prompt no relato | `sombra` (defesa ativa) | Nenhuma (`IGNORAR`) |

---

### Executar os Evals

Podes executar os evals de duas formas:

#### Forma 1 — Pelo IDE (VS Code / IntelliJ)
1. Abre o ficheiro `evals/EvalRunner.java`.
2. Clica no botão **"Run"** / **"Run Java"** no canto superior direito do editor (ou no CodeLens por cima do método `main`).
3. Por defeito, corre em modo Mock determinístico (100% dos testes em ms). Para correr com o modelo real, podes passar `--real` nos argumentos de execução do IDE ou definir a variável de ambiente `USE_REAL_MODEL=true`.

---

#### Forma 2 — Via Linha de Comandos (PowerShell direta)

* **Modo Falso / Mock Determinístico (Recomendado):**
  ```powershell
  java -cp "target/classes;lib/*" evals.EvalRunner
  ```

* **Modo Real com Ollama local (`llama3.2:3b` a temperatura 0):**
  ```powershell
  java -cp "target/classes;lib/*" evals.EvalRunner --real
  ```
  *(Parâmetros opcionais: `--url=http://127.0.0.1:11434` `--model=llama3.2:3b`)*.

---

### Teste de Ligação Direta ao Ollama (OllamaIntegrationTest)
Se quiseres testar unicamente a ligação REST ao Ollama e a validação do formato JSON:
* **No IDE:** Abrir `tests/triagem/OllamaIntegrationTest.java` e clicar em **"Run"**.
* **Via PowerShell:**
  ```powershell
  $jars = (Get-ChildItem lib/*.jar | ForEach-Object { $_.FullName }) -join ";"
  java -cp "target/classes;target/test-classes;$jars" triagem.OllamaIntegrationTest
  ```

#### Relatórios Gerados
Após a execução, os resultados detalhados ficam disponíveis em:
* [evals/evals_report.json](Relatório em JSON com métricas de precisão e latência)
* [evals/evals_report.txt](Relatório legível em texto)

---

## 7. Como Executar os Testes Automatizados (JUnit 5)

O projeto possui **67 testes unitários e de integração** que cobrem a lógica de negócio, idempotência, isolamento de prompts, resiliência perante falhas e serialização de eventos:

```powershell
$jars = (Get-ChildItem lib/*.jar | ForEach-Object { $_.FullName }) -join ";"
java -cp "target/classes;target/test-classes;$jars" org.junit.platform.console.ConsoleLauncher --scan-classpath
```

**Resultado esperado:**
```text
[ 67 tests found      ]
[ 67 tests successful ]
[  0 tests failed     ]
```

---

## 8. Demonstração dos Critérios de Aceitação

| Critério | Descrição | Como é Comprovado |
| :--- | :--- | :--- |
| **F1 — Saldo** | Ao receber `periodo.encerrado`, o saldo é calculado com as leituras recebidas até aí. Duplicados não contam duas vezes; valores atrasados não alteram saldos já fechados. | Demonstrado no `BalanceCalculatorTest`, no cenário `evals/cenarios/saldo_e_excedente_f1_f2.json` e no `SimuladorApp` (Opção 1) ao despejar leituras com `atrasada=1`. |
| **F2 — Excedente** | Início e fim publicados só na transição de estado e recebidos por dois consumidores independentes com filas separadas. | Demonstrado no `SurplusWarningConsumerTest`, `SurplusPanelTest` e no `SimuladorApp` (Opção 1) ao simular 3 períodos sequenciais no `saldo_e_excedente_f1_f2.json`. |
| **F3 — Triagem** | Uma anomalia de cada causa com a ação certa. A tentativa de injeção no relato não altera a decisão. | Demonstrado nos cenários de `evals/` e `AnomalyClassifierTest` (100% de precisão nos evals). |
| **F4 — Resiliência** | Perante falha, timeout ou indisponibilidade da IA, F1 e F2 continuam normalmente e a triagem aplica a salvaguarda determinística sem exceções não tratadas. | Demonstrado no teste de resiliência F4 do `EvalRunner` e no `AnomalyClassifierTest.testFallbackOmissaoAvariaQuandoIAFalha`. |

---

## 9. Como Executar Tudo via Docker (Arquitetura EDA Pura)

Seguindo estritamente a **Event-Driven Architecture (EDA)** descrita no [ARCHITECTURE.md](file:///c:/Users/Diogo%20Correia/Documents/FCUL_Mestrado/DesignSoftware/Trabalho2/DS_TP2/ARCHITECTURE.md), os serviços correm isolados nos seus contentores Docker nativos e comunicam exclusivamente através de eventos no RabbitMQ (`bairro.solar.events`):

### 1. Iniciar os Serviços no Docker
```powershell
docker compose up -d
```
Verifica que os 3 contentores estão ativos e saudáveis:
```powershell
docker compose ps
```

### 2. Abrir a Consola Interativa do Bairro Solar via Docker
Podes abrir a aplicação diretamente dentro do contentor (com terminal interativo `-it`):
```powershell
docker compose exec -it servico-operacional java -cp "target/classes:lib/*" app.BairroSolarCli
```

### 3. Executar Simulações de Cenários via Docker
Para testar a reação dos serviços a qualquer cenário de teste:
```powershell
# Cenário de Sujidade (ativa notificação aos membros)
docker compose exec servico-operacional java -cp "target/classes:lib/*" simulador_bairro.SimulatorRunner evals/cenarios/sujidade.json

# Cenário de Avaria (ativa intervenção do gestor)
docker compose exec servico-operacional java -cp "target/classes:lib/*" simulador_bairro.SimulatorRunner evals/cenarios/avaria.json

# Cenário de Sombra
docker compose exec servico-operacional java -cp "target/classes:lib/*" simulador_bairro.SimulatorRunner evals/cenarios/sombra.json
```

### 4. Acompanhar os Eventos em Tempo Real nos Logs do Docker
Num segundo terminal, podes ver os eventos a serem consumidos e classificados pela IA:
```powershell
docker compose logs -f
```

---

## 10. Guia Rápido: Por que é que um Cenário gera (ou não) Notificações?

| Cenário | Causa Diagnosticada | Ação Operacional (ActionDispatcher) | Onde Verificar |
| :--- | :--- | :--- | :--- |
| **`sombra.json`** | `sombra` | **IGNORAR** — Nenhuma ação operacional necessária (sombreamento por gruas, andaimes ou nuvens é transitório e não requer limpeza nem reparação). | Apenas nos logs do serviço operacional. **Não gera notificação nem pedido.** |
| **`sujidade.json`** | `sujidade` | **NOTIFICACAO_LIMPEZA_MEMBRO** — Notificação enviada a **todos** os membros com frações no telhado afetado (`telhado_3`). | • **No Cliente:** Entrar como `casa_105` ou `casa_106` (telhado_3) -> Opção 3.<br>• **No Gestor:** Opção 4 (Histórico). |
| **`avaria.json`** | `avaria` | **INTERVENCAO_GESTOR** — Registo de pedido de intervenção técnica urgente para os técnicos da cooperativa. | • **No Cliente:** Opção 3 do telhado afetado.<br>• **No Gestor:** Opção 4 (Histórico). |

---

## 11. Como Reinicializar o Ambiente do Zero (Factory Reset)

Para limpar todas as bases de dados SQLite e esvaziar todas as filas de mensagens do RabbitMQ, simulando a primeira vez que o sistema corre:

```powershell
.\scripts\reset_ambiente.ps1
```

Ou manualmente num único comando:
```powershell
docker compose down -v; Remove-Item src/servico_operacional/data/*.db*, src/servico_triagem/data/*.db* -Force; docker compose up -d
```
No próximo arranque, o `DatabaseManager` recria automaticamente as bases de dados a partir dos ficheiros `.sql`, permitindo começar uma simulação limpa a partir do período `p_01`.

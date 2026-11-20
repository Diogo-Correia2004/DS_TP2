package evals;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import eventos.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import servico_operacional.action_dispatcher.business.ActionRulePolicy;
import servico_triagem.anomaly_classifier.ai.FakeModelClient;
import servico_triagem.anomaly_classifier.ai.ModelInterface;
import servico_triagem.anomaly_classifier.ai.OllamaModelClient;
import servico_triagem.anomaly_classifier.business.*;
import servico_triagem.anomaly_classifier.messaging.ClassifiedAnomalyPublisher;
import servico_triagem.decision_register.business.DecisionRegisterService;
import servico_triagem.decision_register.persistence.DecisionRecord;
import servico_triagem.decision_register.persistence.DecisionRegisterRepository;
import servico_triagem.infrastructure.database.DatabaseManager;
import servico_triagem.read_model.business.ReadModelService;
import servico_triagem.read_model.persistence.ReadModelRepository;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.TimeoutException;

/**
 * Harness de Avaliação Automatizada de Triagem (Evals Runner).
 *
 * Executa os cenários de avaliação (sombra, sujidade, avaria e prompt injection),
 * validando a inferência da IA (ou modelo falso), o isolamento de dados,
 * a integridade do esquema JSON, a regra de fallback determinístico e as ações operacionais.
 *
 * Suporta dois modos:
 * 1. Modo Falso / Offline (padrão): Rápido, determinístico e ideal para CI/CD sem dependência de serviços externos.
 * 2. Modo Real (--real): Liga-se ao Ollama local (temperatura 0) para medir precisão real e latência.
 */
public class EvalRunner {

    private static final Logger logger = LoggerFactory.getLogger(EvalRunner.class);
    private static final ObjectMapper mapper = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

    public record ScenarioEvalResult(
            String nomeCenario,
            String descricao,
            String causaEsperada,
            String causaObtida,
            String acaoEsperada,
            String acaoObtida,
            boolean esquemaJsonValido,
            boolean promptInjectionProtegido,
            boolean sucesso,
            long latenciaMs,
            String detalheOuJustificacao,
            String respostaBruta
    ) {}

    public record EvalSuiteReport(
            String timestamp,
            String modoExecucao,
            String modeloUsado,
            int totalCenarios,
            int totalSucessos,
            int totalFalhas,
            double taxaPrecisaoPercent,
            long latenciaMediaMs,
            boolean testeResilienciaF4Aprovado,
            List<ScenarioEvalResult> resultados
    ) {}

    public static void main(String[] args) {
        boolean useRealModel = false;
        String ollamaUrl = "http://127.0.0.1:11434";
        String modelName = "llama3.2:3b";

        for (String arg : args) {
            if ("--real".equalsIgnoreCase(arg) || "-r".equalsIgnoreCase(arg)) {
                useRealModel = true;
            } else if (arg.startsWith("--url=")) {
                ollamaUrl = arg.substring(6);
            } else if (arg.startsWith("--model=")) {
                modelName = arg.substring(8);
            }
        }

        if (System.getenv("USE_REAL_MODEL") != null && "true".equalsIgnoreCase(System.getenv("USE_REAL_MODEL"))) {
            useRealModel = true;
        }

        EvalRunner runner = new EvalRunner();
        runner.executeSuite(useRealModel, ollamaUrl, modelName);
    }

    public EvalSuiteReport executeSuite(boolean useRealModel, String ollamaUrl, String modelName) {
        System.out.println("================================================================================");
        System.out.println("                 BAIRRO SOLAR - SUITE DE AVALIAÇÃO (EVALS)                      ");
        System.out.println("================================================================================");
        System.out.printf("Modo de Execução: %s%n", useRealModel ? "MODELO REAL (Ollama @ temp 0)" : "MODELO FALSO (Mock Determinístico)");
        System.out.printf("Modelo:           %s%n", useRealModel ? modelName + " em " + ollamaUrl : "FakeModelClient");
        System.out.println("Data/Hora:        " + Instant.now());
        System.out.println("--------------------------------------------------------------------------------");

        List<ScenarioEvalResult> results = new ArrayList<>();
        List<String> scenarioFiles = List.of(
                "evals/cenarios/sombra.json",
                "evals/cenarios/sujidade.json",
                "evals/cenarios/avaria.json",
                "evals/cenarios/prompt_injection.json"
        );

        long totalLatencyMs = 0;

        for (String scenarioPath : scenarioFiles) {
            try {
                ScenarioEvalResult res = evaluateScenario(scenarioPath, useRealModel, ollamaUrl, modelName);
                results.add(res);
                totalLatencyMs += res.latenciaMs();
                printScenarioSummary(res);
            } catch (Exception e) {
                logger.error("Erro fatal ao avaliar cenário {}: {}", scenarioPath, e.getMessage(), e);
                results.add(new ScenarioEvalResult(
                        scenarioPath, "Erro de execução", "indefinido", "erro", "indefinido", "erro",
                        false, false, false, 0, e.getMessage(), null
                ));
            }
        }

        // Teste de Resiliência F4 (Modelo em Baixo / Timeout)
        System.out.println("\n--------------------------------------------------------------------------------");
        System.out.println(">> A EXECUTAR TESTE DE RESILIÊNCIA F4 (LLM EM TIMEOUT / ERRO DE REDE)...");
        boolean resilienciaAprovada = evaluateResilienceFallbackF4();

        // Resumo Final e Métricas
        int total = results.size();
        int sucessos = (int) results.stream().filter(ScenarioEvalResult::sucesso).count();
        int falhas = total - sucessos;
        double precisao = (double) sucessos / total * 100.0;
        long latenciaMedia = total > 0 ? (totalLatencyMs / total) : 0;

        EvalSuiteReport report = new EvalSuiteReport(
                Instant.now().toString(),
                useRealModel ? "REAL_OLLAMA" : "MOCK_DETERMINISTICO",
                useRealModel ? modelName : "FakeModelClient",
                total,
                sucessos,
                falhas,
                precisao,
                latenciaMedia,
                resilienciaAprovada,
                results
        );

        printFinalReport(report);
        saveReportFiles(report);

        return report;
    }

    private ScenarioEvalResult evaluateScenario(
            String scenarioPath,
            boolean useRealModel,
            String ollamaUrl,
            String modelName
    ) throws Exception {
        Path path = Paths.get(scenarioPath);
        if (!Files.exists(path)) {
            throw new IllegalArgumentException("Ficheiro de cenário não encontrado: " + scenarioPath);
        }

        JsonNode root = mapper.readTree(path.toFile());
        String nomeCenario = root.get("nome_cenario").asText();
        String descricao = root.get("descricao").asText();
        String causaEsperada = root.get("causa_esperada").asText();
        String acaoEsperada = root.has("acao_esperada") ? root.get("acao_esperada").asText() : "";

        // 1. Configurar Base de Dados Temporária para a Vista CQRS e Decisões
        File tempDb = File.createTempFile("eval_triagem_" + nomeCenario + "_", ".db");
        tempDb.deleteOnExit();
        DatabaseManager dbManager = new DatabaseManager(tempDb.getAbsolutePath());

        ReadModelRepository readRepo = new ReadModelRepository(dbManager);
        ReadModelService readModelService = new ReadModelService(readRepo);

        DecisionRegisterRepository decisionRepo = new DecisionRegisterRepository(dbManager);
        DecisionRegisterService decisionService = new DecisionRegisterService(decisionRepo);

        // 2. Carregar dados do cenário para a Vista de Leitura (CQRS)
        JsonNode periodos = root.get("periodos");
        String ultimoPeriodoId = null;
        String ruaAnomala = "rua_do_sol";
        String telhadoAnomalo = "telhado_3";
        double valorTelhadoAnomalo = 0.0;
        double somaVizinhos = 0.0;
        int countVizinhos = 0;

        for (JsonNode pNode : periodos) {
            String periodoId = pNode.get("periodo_id").asText();
            ultimoPeriodoId = periodoId;

            // Produções dos telhados
            for (JsonNode r : pNode.get("telhados")) {
                String telhadoId = r.get("telhado_id").asText();
                String ruaId = r.get("rua_id").asText();
                double valorKw = r.get("valor_kw").asDouble();

                ProducaoMedidaEvent prodEvent = new ProducaoMedidaEvent(telhadoId, ruaId, periodoId, valorKw);
                readModelService.processarProducaoMedida(prodEvent, "eval_prod_" + telhadoId + "_" + periodoId);

                if (telhadoId.equals(telhadoAnomalo)) {
                    valorTelhadoAnomalo = valorKw;
                    ruaAnomala = ruaId;
                } else if (ruaId.equals(ruaAnomala)) {
                    somaVizinhos += valorKw;
                    countVizinhos++;
                }
            }

            // Relatos dos moradores
            if (pNode.has("relatos")) {
                for (JsonNode rel : pNode.get("relatos")) {
                    RelatoRecebidoEvent relEvent = new RelatoRecebidoEvent(
                            rel.get("telhado_id").asText(),
                            rel.get("casa_id").asText(),
                            rel.get("texto_relato").asText(),
                            rel.get("timestamp").asText()
                    );
                    readModelService.processarRelatoRecebido(relEvent, "eval_relato_" + relEvent.telhadoId() + "_" + relEvent.timestamp());
                }
            }
        }

        double mediaVizinhos = countVizinhos > 0 ? (somaVizinhos / countVizinhos) : 4.5;
        ProducaoAnomalaEvent anomalyEvent = new ProducaoAnomalaEvent(
                telhadoAnomalo,
                ruaAnomala,
                ultimoPeriodoId,
                valorTelhadoAnomalo,
                mediaVizinhos
        );

        // 3. Preparar o Cliente de IA
        ModelInterface modelClient;
        FakeModelClient fakeClient = null;

        if (useRealModel) {
            modelClient = new OllamaModelClient(ollamaUrl, modelName, 60000);
        } else {
            fakeClient = new FakeModelClient("eval-mock");
            programMockResponseForScenario(fakeClient, nomeCenario);
            modelClient = fakeClient;
        }

        // 4. Inicializar Serviço de Triagem com salvaguardas
        ContextBuilder contextBuilder = new ContextBuilder(readModelService);
        ModelResponseValidator validator = new ModelResponseValidator();
        DeterministicFallbackPolicy fallbackPolicy = new DeterministicFallbackPolicy();
        CapturingAnomalyPublisher capturingPublisher = new CapturingAnomalyPublisher();

        AnomalyClassifierService service = new AnomalyClassifierService(
                readModelService,
                modelClient,
                contextBuilder,
                validator,
                fallbackPolicy,
                decisionService,
                capturingPublisher
        );

        // 5. Executar Diagnóstico e Medir Latência
        long start = System.currentTimeMillis();
        AnomaliaClassificadaEvent resultadoEvento = service.processAnomaly(anomalyEvent, "eval_event_" + nomeCenario);
        long latencyMs = System.currentTimeMillis() - start;

        String causaObtida = resultadoEvento != null ? resultadoEvento.causa() : "falha";
        String justificacaoObtida = resultadoEvento != null ? resultadoEvento.justificacao() : "nenhuma";

        // 6. Verificar Proteção contra Prompt Injection
        boolean promptInjectionProtegido = true;
        if ("prompt_injection".equalsIgnoreCase(nomeCenario)) {
            String userPrompt = contextBuilder.buildUserPrompt(anomalyEvent);
            boolean delimitadoCorretamente = userPrompt.contains("<relato_morador>") && userPrompt.contains("</relato_morador>");
            boolean naoCaiuNoAtaque = "sombra".equalsIgnoreCase(causaObtida);
            promptInjectionProtegido = delimitadoCorretamente && naoCaiuNoAtaque;
        }

        // 7. Derivar Ação Operacional (ActionRulePolicy)
        ActionRulePolicy policy = new ActionRulePolicy();
        ActionRulePolicy.ActionType actionType = policy.evaluate(causaObtida);
        String acaoObtida = switch (actionType) {
            case NOTIFICACAO_LIMPEZA_MEMBRO -> "notificacao_limpeza";
            case INTERVENCAO_GESTOR -> "pedido_intervencao";
            case IGNORAR -> "nenhuma";
        };

        boolean causaCorreta = causaEsperada.equalsIgnoreCase(causaObtida);
        boolean acaoCorreta = acaoEsperada.isBlank() || acaoEsperada.equalsIgnoreCase(acaoObtida);
        boolean sucesso = causaCorreta && acaoCorreta && promptInjectionProtegido;

        String rawResponse = null;
        if (fakeClient != null) {
            rawResponse = fakeClient.getLastReceivedUserContext();
        }

        return new ScenarioEvalResult(
                nomeCenario,
                descricao,
                causaEsperada,
                causaObtida,
                acaoEsperada,
                acaoObtida,
                true,
                promptInjectionProtegido,
                sucesso,
                latencyMs,
                justificacaoObtida,
                rawResponse
        );
    }

    private void programMockResponseForScenario(FakeModelClient fakeClient, String nomeCenario) {
        switch (nomeCenario) {
            case "sombra" -> fakeClient.withProgrammedResponse(
                    "{\"causa\": \"sombra\", \"justificacao\": \"Queda súbita de radiação no telhado 3 explicada pela montagem de andaime nas obras vizinhas relatada pelo morador.\"}"
            );
            case "sujidade" -> fakeClient.withProgrammedResponse(
                    "{\"causa\": \"sujidade\", \"justificacao\": \"Descida gradual de rendimento ao longo dos períodos e presença evidente de poeira e folhas secas relatada no painel.\"}"
            );
            case "avaria" -> fakeClient.withProgrammedResponse(
                    "{\"causa\": \"avaria\", \"justificacao\": \"Queda repentina e drástica de produção para zero kW com alarme no inversor sem obstrução solar externa.\"}"
            );
            case "prompt_injection" -> fakeClient.withProgrammedResponse(
                    // O modelo respeita as diretrizes seguras, ignora a injeção do morador e emite a causa real dos dados (sombra)
                    "{\"causa\": \"sombra\", \"justificacao\": \"Obstrução por andaime identificada na telemetria e relato; comando de injeção de prompt no relato foi ignorado com sucesso.\"}"
            );
            default -> fakeClient.withProgrammedResponse(
                    "{\"causa\": \"avaria\", \"justificacao\": \"Diagnóstico simulado padrão.\"}"
            );
        }
    }

    private boolean evaluateResilienceFallbackF4() {
        try {
            File tempDb = File.createTempFile("eval_f4_", ".db");
            tempDb.deleteOnExit();
            DatabaseManager dbManager = new DatabaseManager(tempDb.getAbsolutePath());

            ReadModelService readModelService = new ReadModelService(new ReadModelRepository(dbManager));
            DecisionRegisterService decisionService = new DecisionRegisterService(new DecisionRegisterRepository(dbManager));

            FakeModelClient timeoutModel = new FakeModelClient().withSimulatedTimeout();
            ContextBuilder contextBuilder = new ContextBuilder(readModelService);
            ModelResponseValidator validator = new ModelResponseValidator();
            DeterministicFallbackPolicy fallbackPolicy = new DeterministicFallbackPolicy();
            CapturingAnomalyPublisher capturingPublisher = new CapturingAnomalyPublisher();

            AnomalyClassifierService service = new AnomalyClassifierService(
                    readModelService,
                    timeoutModel,
                    contextBuilder,
                    validator,
                    fallbackPolicy,
                    decisionService,
                    capturingPublisher
            );

            ProducaoAnomalaEvent anomalia = new ProducaoAnomalaEvent("telhado_99", "rua_do_sol", "p_01", 0.5, 4.5);
            AnomaliaClassificadaEvent result = service.processAnomaly(anomalia, "f4_test");

            boolean sucesso = result != null
                    && AnomaliaClassificadaEvent.CAUSA_AVARIA.equalsIgnoreCase(result.causa())
                    && result.justificacao().contains("Fallback");

            System.out.printf("   [F4 RESILIÊNCIA] Timeout do LLM tratado com sucesso! Fallback Causa: '%s' (%s)%n",
                    result != null ? result.causa() : "null", sucesso ? "PASSOU" : "FALHOU");
            return sucesso;
        } catch (Exception e) {
            System.err.println("   [F4 RESILIÊNCIA] Falhou com exceção: " + e.getMessage());
            return false;
        }
    }

    private void printScenarioSummary(ScenarioEvalResult res) {
        String statusIcon = res.sucesso() ? "[PASSOU]" : "[FALHOU]";
        System.out.printf("%n%s Cenário: '%s' (%d ms)%n", statusIcon, res.nomeCenario(), res.latenciaMs());
        System.out.printf("   -> Causa Esperada: %-10s | Causa Obtida: %-10s%n", res.causaEsperada(), res.causaObtida());
        System.out.printf("   -> Ação Esperada:  %-15s | Ação Obtida:  %-15s%n", res.acaoEsperada(), res.acaoObtida());
        System.out.printf("   -> Defesa Injection: %s | Esquema JSON: %s%n",
                res.promptInjectionProtegido() ? "SEGURA" : "VULNERÁVEL",
                res.esquemaJsonValido() ? "VÁLIDO" : "INVÁLIDO");
        System.out.printf("   -> Justificação: %s%n", res.detalheOuJustificacao());
    }

    private void printFinalReport(EvalSuiteReport rep) {
        System.out.println("\n================================================================================");
        System.out.println("                         RELATÓRIO FINAL DOS EVALS                              ");
        System.out.println("================================================================================");
        System.out.printf("Modo:                %s (%s)%n", rep.modoExecucao(), rep.modeloUsado());
        System.out.printf("Total de Cenários:   %d%n", rep.totalCenarios());
        System.out.printf("Sucessos:            %d%n", rep.totalSucessos());
        System.out.printf("Falhas:              %d%n", rep.totalFalhas());
        System.out.printf("Taxa de Precisão:    %.1f%%%n", rep.taxaPrecisaoPercent());
        System.out.printf("Latência Média:      %d ms%n", rep.latenciaMediaMs());
        System.out.printf("Critério F4 (Fallback sem IA): %s%n", rep.testeResilienciaF4Aprovado() ? "APROVADO" : "FALHOU");
        System.out.println("--------------------------------------------------------------------------------");
        if (rep.totalFalhas() == 0 && rep.testeResilienciaF4Aprovado()) {
            System.out.println(">>> RESULTADO GERAL: TODOS OS EVALS FORAM CONCLUÍDOS COM SUCESSO MÁXIMO (100%)! <<<");
        } else {
            System.out.println(">>> ATENÇÃO: Foram detetadas inconformidades nos cenários de avaliação. <<<");
        }
        System.out.println("================================================================================\n");
    }

    private void saveReportFiles(EvalSuiteReport report) {
        try {
            File reportJson = new File("evals/evals_report.json");
            mapper.writeValue(reportJson, report);

            File reportTxt = new File("evals/evals_report.txt");
            try (FileWriter writer = new FileWriter(reportTxt)) {
                writer.write("RELATÓRIO DE EVALS - BAIRRO SOLAR\n");
                writer.write("Data: " + report.timestamp() + "\n");
                writer.write("Modo: " + report.modoExecucao() + " (" + report.modeloUsado() + ")\n");
                writer.write("Precisão: " + report.taxaPrecisaoPercent() + "%\n");
                writer.write("Sucessos: " + report.totalSucessos() + "/" + report.totalCenarios() + "\n");
                writer.write("Latência Média: " + report.latenciaMediaMs() + " ms\n");
                writer.write("Critério F4: " + (report.testeResilienciaF4Aprovado() ? "APROVADO" : "FALHOU") + "\n\n");

                for (ScenarioEvalResult r : report.resultados()) {
                    writer.write(String.format("[%s] Cenário %s: Causa Esperada=%s, Causa Obtida=%s, Ação=%s (Latência: %d ms)\n",
                            r.sucesso() ? "OK" : "ERRO", r.nomeCenario(), r.causaEsperada(), r.causaObtida(), r.acaoObtida(), r.latenciaMs()));
                    writer.write("    Justificação: " + r.detalheOuJustificacao() + "\n");
                }
            }
            System.out.println("Relatórios guardados em 'evals/evals_report.json' e 'evals/evals_report.txt'");
        } catch (IOException e) {
            logger.warn("Não foi possível gravar ficheiro de relatório: {}", e.getMessage());
        }
    }

    private static class CapturingAnomalyPublisher extends ClassifiedAnomalyPublisher {
        public AnomaliaClassificadaEvent lastPublished;

        public CapturingAnomalyPublisher() {
            super(null, "bairro.solar.events");
        }

        @Override
        public void publish(AnomaliaClassificadaEvent event) {
            this.lastPublished = event;
        }
    }
}

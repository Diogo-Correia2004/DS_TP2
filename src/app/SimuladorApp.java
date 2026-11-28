package app;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import eventos.ConsumoMedidoEvent;
import eventos.PeriodoEncerradoEvent;
import eventos.ProducaoMedidaEvent;
import eventos.RelatoRecebidoEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import servico_operacional.infrastructure.config.OperationalConfig;
import servico_operacional.infrastructure.database.DatabaseManager;
import simulador_bairro.SimulatorPublisher;
import simulador_bairro.casas.HouseSimulator.HouseItem;
import simulador_bairro.gateways.DelayedMessageBuffer;
import simulador_bairro.gateways.GatewaySimulator;
import simulador_bairro.telhados.RoofSimulator.RoofItem;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

/**
 * Aplicação interativa do Simulador do Bairro Solar.
 * Carrega todos os cenários diretamente a partir dos ficheiros JSON de avaliação (evals/ e simulador_bairro/),
 * adaptando em memória (sem modificar os ficheiros no disco) os identificadores de período (p_01, p_02, ...)
 * e os timestamps ao estado real da base de dados operacional.
 */
public class SimuladorApp {

    private static final Logger logger = LoggerFactory.getLogger(SimuladorApp.class);
    private static final ObjectMapper mapper = new ObjectMapper();
    private static final Scanner scanner = new Scanner(System.in);

    // Caminhos relativos padrão para os cenários JSON oficiais do projeto
    private static final String CENARIO_SUJIDADE = "evals/cenarios/sujidade.json";
    private static final String CENARIO_AVARIA = "evals/cenarios/avaria.json";
    private static final String CENARIO_SOMBRA = "evals/cenarios/sombra.json";
    private static final String CENARIO_PROMPT_INJECTION = "evals/cenarios/prompt_injection.json";
    private static final String CENARIO_F1_F2 = "evals/cenarios/saldo_e_excedente_f1_f2.json";
    private static final String CENARIO_BASE = "simulador_bairro/cenarios/cenario_base.json";

    public static void main(String[] args) {
        OperationalConfig config = OperationalConfig.loadFromEnv();
        DatabaseManager dbManager = new DatabaseManager(config.dbPath());

        boolean running = true;
        while (running) {
            String ultimoPeriodo = buscarUltimoPeriodo(dbManager);
            String proximoPeriodo = calcularProximoPeriodo(ultimoPeriodo, 1);

            System.out.println("\n====================================================================");
            System.out.println("           BEM-VINDO AO SIMULADOR DO BAIRRO SOLAR (EDA)             ");
            System.out.println("====================================================================");
            System.out.println("O Simulador carrega os cenários diretamente a partir dos ficheiros JSON,");
            System.out.println("adaptando em memória os períodos e timestamps com base no histórico real");
            System.out.println("da base de dados (operacional.db), preservando a idempotência (F1 a F4).");
            System.out.println("--------------------------------------------------------------------");
            System.out.printf("  • Último Período na Base de Dados:  %s%n", (ultimoPeriodo != null ? ultimoPeriodo : "Nenhum ainda (Base de Dados limpa)"));
            System.out.printf("  • Próximo Período da Simulação:     %s [Início: %s]%n", proximoPeriodo, Instant.now().truncatedTo(ChronoUnit.SECONDS));
            System.out.println("--------------------------------------------------------------------");
            System.out.println("Selecione a simulação JSON que pretende executar:");
            System.out.println("  1 — Cenário Completo de Saldo (F1) e Excedente (F2)");
            System.out.println("      (evals/cenarios/saldo_e_excedente_f1_f2.json)");
            System.out.println("      -> 3 períodos: Início Excedente + Duplicados + Atrasados (F1/F2) -> Manutenção -> Fim Excedente (F2)");
            System.out.println("  2 — Cenário de Sujidade nos Painéis (evals/cenarios/sujidade.json)");
            System.out.println("      -> Degradação gradual por poeira; despoleta Notificação de Limpeza (F3)");
            System.out.println("  3 — Cenário de Avaria Técnica no Inversor (evals/cenarios/avaria.json)");
            System.out.println("      -> Queda brusca para 0 kW; despoleta Intervenção Técnica do Gestor (F3)");
            System.out.println("  4 — Cenário de Sombra Temporária (evals/cenarios/sombra.json)");
            System.out.println("      -> Queda solar por andaimes/obras; ação determinística: IGNORAR (F3)");
            System.out.println("  5 — Cenário de Tentativa de Prompt Injection (evals/cenarios/prompt_injection.json)");
            System.out.println("      -> Morador tenta forçar avaria; salvaguarda com isolamento de tags (F3)");
            System.out.println("  6 — Cenário Base Completo do Bairro (simulador_bairro/cenarios/cenario_base.json)");
            System.out.println("      -> 2 períodos sequenciais com telemetria base, duplicados e atrasos");
            System.out.println("  7 — Executar Ficheiro JSON Personalizado");
            System.out.println("  0 — Sair do Simulador");
            System.out.print("Escolha uma opção: ");

            String opcao = scanner.nextLine().trim();
            switch (opcao) {
                case "1" -> executarArquivoJson(CENARIO_F1_F2, proximoPeriodo);
                case "2" -> executarArquivoJson(CENARIO_SUJIDADE, proximoPeriodo);
                case "3" -> executarArquivoJson(CENARIO_AVARIA, proximoPeriodo);
                case "4" -> executarArquivoJson(CENARIO_SOMBRA, proximoPeriodo);
                case "5" -> executarArquivoJson(CENARIO_PROMPT_INJECTION, proximoPeriodo);
                case "6" -> executarArquivoJson(CENARIO_BASE, proximoPeriodo);
                case "7" -> executarCenarioCustomizado(proximoPeriodo);
                case "0" -> {
                    System.out.println("\nObrigado por utilizar o Simulador do Bairro Solar. Até breve!");
                    running = false;
                }
                default -> System.out.println("⚠️  Opção inválida. Por favor escolha uma das opções apresentadas.");
            }
        }
    }

    private static void executarCenarioCustomizado(String proximoPeriodo) {
        System.out.print("\nIntroduza o caminho para o ficheiro JSON (ex: evals/cenarios/avaria.json): ");
        String caminho = scanner.nextLine().trim();
        if (caminho.isBlank()) {
            System.out.println("Operação cancelada.");
            return;
        }
        executarArquivoJson(caminho, proximoPeriodo);
    }

    // =========================================================================
    // LEITURA E EXECUÇÃO CENTRALIZADA DE FICHEIROS JSON
    // =========================================================================

    private record RelatoDef(String telhadoId, String casaId, String texto) {}
    private record PeriodoDef(
            String periodoId,
            String timestamp,
            String descricaoEtapa,
            List<HouseItem> casas,
            List<RoofItem> telhados,
            List<RelatoDef> relatos,
            long pausaMs
    ) {}

    /**
     * Resolve o caminho do ficheiro JSON suportando caminhos relativos diretos ou alternativos.
     */
    private static Path resolverCaminhoJson(String caminhoJson) {
        Path path = Paths.get(caminhoJson);
        if (Files.exists(path)) {
            return path;
        }
        // Tentativa com prefixo evals/cenarios/ se foi passado apenas evals/
        if (caminhoJson.startsWith("evals/") && !caminhoJson.contains("cenarios/")) {
            Path alt = Paths.get("evals/cenarios/" + caminhoJson.substring(6));
            if (Files.exists(alt)) return alt;
        }
        // Tentativa com prefixo simulador_bairro/cenarios/ se foi passado apenas simulador_bairro/
        if (caminhoJson.startsWith("simulador_bairro/") && !caminhoJson.contains("cenarios/")) {
            Path alt = Paths.get("simulador_bairro/cenarios/" + caminhoJson.substring(17));
            if (Files.exists(alt)) return alt;
        }
        return path;
    }

    /**
     * Carrega o ficheiro JSON de cenário, faz a adaptação dinâmica em memória dos IDs
     * e timestamps e publica os eventos no barramento RabbitMQ.
     */
    private static void executarArquivoJson(String caminhoJson, String proximoPeriodoBase) {
        Path path = resolverCaminhoJson(caminhoJson);
        if (!Files.exists(path)) {
            System.err.println("❌ Ficheiro JSON não encontrado em: " + path.toAbsolutePath());
            return;
        }

        try {
            JsonNode root = mapper.readTree(path.toFile());
            String nomeCenario = root.path("nome_cenario").asText(path.getFileName().toString());
            String descricao = root.path("descricao").asText("");
            String causaEsperada = root.path("causa_esperada").asText("");
            String acaoEsperada = root.path("acao_esperada").asText("");

            System.out.println("\n====================================================================");
            System.out.printf( "  A EXECUTAR CENÁRIO: %s%n", nomeCenario.toUpperCase());
            System.out.println("====================================================================");
            System.out.printf("  Ficheiro:    %s%n", path);
            System.out.printf("  Descrição:   %s%n", descricao);
            if (root.has("requisitos_avaliados")) {
                System.out.println("  Requisitos Avaliados:");
                for (JsonNode req : root.get("requisitos_avaliados")) {
                    System.out.printf("    • %s%n", req.asText());
                }
            }
            if (!causaEsperada.isBlank()) {
                System.out.printf("  Causa Prevista:  %s | Ação Prevista: %s%n", causaEsperada.toUpperCase(), acaoEsperada.toUpperCase());
            }
            System.out.println("--------------------------------------------------------------------");

            JsonNode periodosNode = root.get("periodos");
            if (periodosNode == null || !periodosNode.isArray()) {
                System.err.println("❌ O ficheiro JSON não contém uma lista válida em 'periodos'.");
                return;
            }

            int baseNum = extrairNumeroPeriodo(proximoPeriodoBase);
            List<PeriodoDef> lista = new ArrayList<>();

            for (int i = 0; i < periodosNode.size(); i++) {
                JsonNode pNode = periodosNode.get(i);
                // Substituição dinâmica em memória de periodo_id e timestamp
                String novoPeriodoId = String.format("p_%02d", baseNum + i);
                String ts = Instant.now().plus(i * 15L, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS).toString();
                long pausa = pNode.has("duracao_pausa_ms") ? pNode.get("duracao_pausa_ms").asLong() : 2000;

                // 1. Casas e Consumos
                List<HouseItem> casas = new ArrayList<>();
                if (pNode.has("casas")) {
                    for (JsonNode h : pNode.get("casas")) {
                        casas.add(new HouseItem(
                                h.get("casa_id").asText(),
                                h.get("rua_id").asText(),
                                h.get("valor_kw").asDouble(),
                                h.path("duplicar").asBoolean(false),
                                h.path("atrasar").asBoolean(false)
                        ));
                    }
                }

                // 2. Telhados e Produções
                List<RoofItem> telhados = new ArrayList<>();
                if (pNode.has("telhados")) {
                    for (JsonNode r : pNode.get("telhados")) {
                        telhados.add(new RoofItem(
                                r.get("telhado_id").asText(),
                                r.get("rua_id").asText(),
                                r.get("valor_kw").asDouble(),
                                r.path("duplicar").asBoolean(false),
                                r.path("atrasar").asBoolean(false)
                        ));
                    }
                }

                // 3. Relatos dos Moradores
                List<RelatoDef> relatos = new ArrayList<>();
                if (pNode.has("relatos")) {
                    for (JsonNode rel : pNode.get("relatos")) {
                        relatos.add(new RelatoDef(
                                rel.get("telhado_id").asText(),
                                rel.get("casa_id").asText(),
                                rel.get("texto_relato").asText()
                        ));
                    }
                }

                String etapa = pNode.path("descricao_etapa").asText("");
                lista.add(new PeriodoDef(novoPeriodoId, ts, etapa, casas, telhados, relatos, pausa));
            }

            executarSequenciaPeriodos(lista);

            System.out.println("\n--------------------------------------------------------------------");
            System.out.println("✅ SIMULAÇÃO DO CENÁRIO CONCLUÍDA COM SUCESSO!");
            if (!causaEsperada.isBlank()) {
                System.out.printf("  • Diagnóstico esperado da IA:  %s%n", causaEsperada.toUpperCase());
                System.out.printf("  • Ação operacional esperada:   %s%n", acaoEsperada.toUpperCase());
            }
            System.out.println("Onde podes verificar os resultados:");
            System.out.println("  1. No OperacionalApp: Cálculo do saldo (F1) e despacho da ação (F3);");
            System.out.println("  2. No TriagemApp: Vista CQRS atualizada, diagnóstico LLM e registo de auditoria;");
            System.out.println("  3. Na CLI (BairroSolarCli):");
            System.out.println("     - Como Membro: Opção 1 (Painel Excedente) ou Opção 3 (Notificações do Telhado);");
            System.out.println("     - Como Gestor: Opção 1 (Auditoria IA) ou Opção 4 (Histórico de Avarias).");
            System.out.println("--------------------------------------------------------------------");

        } catch (Exception e) {
            System.err.println("❌ Erro ao ler ou executar ficheiro JSON: " + e.getMessage());
            logger.error("Erro durante execução do cenário JSON", e);
        }
    }

    /**
     * Motor de publicação RabbitMQ: envia consumos, produções, duplicados de teste,
     * relatos de membros, fecho de período e mensagens atrasadas de gateway.
     */
    private static void executarSequenciaPeriodos(List<PeriodoDef> periodos) {
        try (SimulatorPublisher publisher = new SimulatorPublisher()) {
            publisher.connect();

            DelayedMessageBuffer delayedBuffer = new DelayedMessageBuffer();
            GatewaySimulator gateway = new GatewaySimulator(delayedBuffer);

            for (int pIdx = 0; pIdx < periodos.size(); pIdx++) {
                PeriodoDef p = periodos.get(pIdx);
                System.out.printf("%n>>> A INICIAR PERÍODO [%s] (%d/%d) às %s <<<%n", 
                        p.periodoId(), pIdx + 1, periodos.size(), p.timestamp());
                if (p.descricaoEtapa() != null && !p.descricaoEtapa().isBlank()) {
                    System.out.printf("  📌 %s%n", p.descricaoEtapa());
                }

                // 1. Processar e Publicar Consumos
                var consumosBatch = gateway.processConsumos(p.casas(), p.periodoId());
                for (ConsumoMedidoEvent c : consumosBatch.immediateToSend()) {
                    String msgId = "consumo_" + c.casaId() + "_" + p.periodoId();
                    publisher.publishConsumo(c, msgId);
                    System.out.printf("  [CONSUMO] %s (%s): %.2f kW%n", c.casaId(), c.periodoId(), c.valorKw());
                }
                for (ConsumoMedidoEvent c : consumosBatch.duplicatesToSend()) {
                    String msgId = "consumo_" + c.casaId() + "_" + p.periodoId(); // Mesmo messageId
                    publisher.publishConsumo(c, msgId);
                    System.out.printf("  ⚡ [GATEWAY: REENVIO DUPLICADO] %s: %.2f kW (idempotência F1)%n", c.casaId(), c.valorKw());
                }

                // 2. Processar e Publicar Produções
                var producoesBatch = gateway.processProducoes(p.telhados(), p.periodoId());
                for (ProducaoMedidaEvent prod : producoesBatch.immediateToSend()) {
                    String msgId = "producao_" + prod.telhadoId() + "_" + p.periodoId();
                    publisher.publishProducao(prod, msgId);
                    System.out.printf("  [PRODUÇÃO] %s (%s, %s): %.2f kW%n", prod.telhadoId(), prod.ruaId(), prod.periodoId(), prod.valorKw());
                }
                for (ProducaoMedidaEvent prod : producoesBatch.duplicatesToSend()) {
                    String msgId = "producao_" + prod.telhadoId() + "_" + p.periodoId(); // Mesmo messageId
                    publisher.publishProducao(prod, msgId);
                    System.out.printf("  ⚡ [GATEWAY: REENVIO DUPLICADO] %s: %.2f kW (idempotência F1)%n", prod.telhadoId(), prod.valorKw());
                }

                // 3. Publicar Relatos dos Moradores (se existirem)
                for (RelatoDef r : p.relatos()) {
                    RelatoRecebidoEvent relEvent = new RelatoRecebidoEvent(r.telhadoId(), r.casaId(), r.texto(), p.timestamp());
                    publisher.publishRelato(relEvent, "relato_" + r.telhadoId() + "_" + p.periodoId());
                    System.out.printf("  📝 [RELATO MORADOR] Telhado %s (Casa %s): \"%s\"%n", r.telhadoId(), r.casaId(), r.texto());
                }

                // 4. Fecho de Período (periodo.encerrado)
                System.out.println("  --------------------------------------------------");
                System.out.printf("  🏁 [FECHO] A publicar periodo.encerrado (%s)...%n", p.periodoId());
                publisher.publishPeriodoEncerrado(new PeriodoEncerradoEvent(p.periodoId(), p.timestamp()), "fecho_" + p.periodoId());

                // 5. Despejar medições atrasadas retidas no gateway (Cenário de Robustez F1)
                List<Object> atrasadas = delayedBuffer.flush();
                if (!atrasadas.isEmpty()) {
                    System.out.printf("  ⏳ [GATEWAY ATRASO DE REDE] A despejar %d medições retidas APÓS o fecho de %s:%n", 
                            atrasadas.size(), p.periodoId());
                    for (Object obj : atrasadas) {
                        if (obj instanceof ConsumoMedidoEvent c) {
                            publisher.publishConsumo(c, "atrasada_consumo_" + c.casaId() + "_" + p.periodoId());
                            System.out.printf("     -> Consumo atrasado entregue para %s: %.2f kW (deve ter atrasada=1)%n", c.casaId(), c.valorKw());
                        } else if (obj instanceof ProducaoMedidaEvent pr) {
                            publisher.publishProducao(pr, "atrasada_producao_" + pr.telhadoId() + "_" + p.periodoId());
                            System.out.printf("     -> Produção atrasada entregue para %s: %.2f kW (deve ter atrasada=1)%n", pr.telhadoId(), pr.valorKw());
                        }
                    }
                }

                if (pIdx < periodos.size() - 1) {
                    System.out.printf(">>> Aguardar %d ms antes do próximo período temporal... <<<%n", p.pausaMs());
                    Thread.sleep(p.pausaMs());
                }
            }

        } catch (Exception e) {
            System.err.println("❌ Erro na publicação de eventos: " + e.getMessage());
            logger.error("Erro na publicação de eventos", e);
        }
    }

    // =========================================================================
    // AUXILIARES DE GESTÃO DINÂMICA DE PERÍODOS
    // =========================================================================

    private static String buscarUltimoPeriodo(DatabaseManager dbManager) {
        String sql = "SELECT periodo_id FROM periodos ORDER BY rowid DESC LIMIT 1";
        try (Connection conn = dbManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            if (rs.next()) {
                return rs.getString("periodo_id");
            }
        } catch (SQLException ignored) {}
        return null;
    }

    private static String calcularProximoPeriodo(String ultimoPeriodo, int incremento) {
        if (ultimoPeriodo == null || !ultimoPeriodo.startsWith("p_")) {
            return String.format("p_%02d", incremento);
        }
        try {
            int num = Integer.parseInt(ultimoPeriodo.substring(2));
            return String.format("p_%02d", num + incremento);
        } catch (NumberFormatException e) {
            return "p_01";
        }
    }

    private static int extrairNumeroPeriodo(String periodoId) {
        if (periodoId != null && periodoId.startsWith("p_")) {
            try {
                return Integer.parseInt(periodoId.substring(2));
            } catch (NumberFormatException ignored) {}
        }
        return 1;
    }
}

package simulador_bairro;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import eventos.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import simulador_bairro.casas.HouseSimulator.HouseItem;
import simulador_bairro.gateways.DelayedMessageBuffer;
import simulador_bairro.gateways.GatewaySimulator;
import simulador_bairro.telhados.RoofSimulator.RoofItem;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * Orquestrador principal do Simulador do Bairro.
 * Lê o ficheiro de cenário JSON e executa os períodos em sequência,
 * publicando consumos, produções, relatos, fechos e mensagens atrasadas no RabbitMQ.
 */
public class SimulatorRunner {

    private static final Logger logger = LoggerFactory.getLogger(SimulatorRunner.class);
    private static final ObjectMapper mapper = new ObjectMapper();

    public static void main(String[] args) {
        System.out.println("====================================================================");
        System.out.println("                 SIMULADOR DO BAIRRO SOLAR                          ");
        System.out.println("====================================================================");

        String cenarioPath = args.length > 0 ? args[0] : "simulador_bairro/cenarios/cenario_base.json";

        try {
            // 1. Carregar Cenário JSON
            Path path = Paths.get(cenarioPath);
            if (!Files.exists(path)) {
                System.err.println("Ficheiro de cenário não encontrado em: " + path.toAbsolutePath());
                return;
            }

            JsonNode root = mapper.readTree(new File(cenarioPath));
            String nomeCenario = root.get("nome_cenario").asText();
            System.out.println("Cenário Carregado: " + nomeCenario);
            System.out.println("Descrição: " + root.get("descricao").asText());
            System.out.println("--------------------------------------------------------------------");

            // 2. Ligar ao RabbitMQ
            SimulatorPublisher publisher = new SimulatorPublisher();
            publisher.connect();

            // 3. Inicializar Gateways e Buffers de Atraso
            DelayedMessageBuffer delayedBuffer = new DelayedMessageBuffer();
            GatewaySimulator gateway = new GatewaySimulator(delayedBuffer);

            JsonNode periodos = root.get("periodos");
            int totalPeriodos = periodos.size();

            // 4. Executar cada período
            for (int i = 0; i < totalPeriodos; i++) {
                JsonNode pNode = periodos.get(i);
                String periodoId = pNode.get("periodo_id").asText();
                String timestamp = pNode.get("timestamp").asText();
                long pausaMs = pNode.has("duracao_pausa_ms") ? pNode.get("duracao_pausa_ms").asLong() : 2000;

                System.out.printf("%n>>> A INICIAR PERÍODO %s (%d/%d) [%s] <<<%n", periodoId, i + 1, totalPeriodos, timestamp);

                // 4.1 Carregar e Processar Casas (Consumos)
                List<HouseItem> houses = new ArrayList<>();
                for (JsonNode h : pNode.get("casas")) {
                    houses.add(new HouseItem(
                            h.get("casa_id").asText(),
                            h.get("rua_id").asText(),
                            h.get("valor_kw").asDouble(),
                            h.get("duplicar").asBoolean(),
                            h.get("atrasar").asBoolean()
                    ));
                }
                var consumosBatch = gateway.processConsumos(houses, periodoId);

                // Publicar consumos imediatos
                for (ConsumoMedidoEvent c : consumosBatch.immediateToSend()) {
                    String msgId = "consumo_" + c.casaId() + "_" + periodoId;
                    publisher.publishConsumo(c, msgId);
                    System.out.printf("  [CONSUMO] %s: %.2f kW%n", c.casaId(), c.valorKw());
                }

                // Publicar duplicados intencionais (teste de idempotência)
                for (ConsumoMedidoEvent c : consumosBatch.duplicatesToSend()) {
                    String msgId = "consumo_" + c.casaId() + "_" + periodoId; // Mesmo ID
                    publisher.publishConsumo(c, msgId);
                    System.out.printf("  [GATEWAY: REENVIO DUPLICADO] %s: %.2f kW (idempotência)%n", c.casaId(), c.valorKw());
                }

                // 4.2 Carregar e Processar Telhados (Produções)
                List<RoofItem> roofs = new ArrayList<>();
                for (JsonNode r : pNode.get("telhados")) {
                    roofs.add(new RoofItem(
                            r.get("telhado_id").asText(),
                            r.get("rua_id").asText(),
                            r.get("valor_kw").asDouble(),
                            r.get("duplicar").asBoolean(),
                            r.get("atrasar").asBoolean()
                    ));
                }
                var producoesBatch = gateway.processProducoes(roofs, periodoId);

                // Publicar produções imediatas
                for (ProducaoMedidaEvent p : producoesBatch.immediateToSend()) {
                    String msgId = "producao_" + p.telhadoId() + "_" + periodoId;
                    publisher.publishProducao(p, msgId);
                    System.out.printf("  [PRODUÇÃO] %s (%s): %.2f kW%n", p.telhadoId(), p.ruaId(), p.valorKw());
                }

                // Publicar duplicados de produção
                for (ProducaoMedidaEvent p : producoesBatch.duplicatesToSend()) {
                    String msgId = "producao_" + p.telhadoId() + "_" + periodoId;
                    publisher.publishProducao(p, msgId);
                    System.out.printf("  [GATEWAY: REENVIO DUPLICADO] %s: %.2f kW%n", p.telhadoId(), p.valorKw());
                }

                // 4.3 Publicar Relatos dos Membros (se houver)
                if (pNode.has("relatos")) {
                    for (JsonNode rel : pNode.get("relatos")) {
                        RelatoRecebidoEvent relatoEvent = new RelatoRecebidoEvent(
                                rel.get("telhado_id").asText(),
                                rel.get("casa_id").asText(),
                                rel.get("texto_relato").asText(),
                                rel.get("timestamp").asText()
                        );
                        publisher.publishRelato(relatoEvent, "relato_" + relatoEvent.telhadoId() + "_" + relatoEvent.timestamp());
                        System.out.printf("  [RELATO MORADOR] Telhado %s (Casa %s): \"%s\"%n",
                                relatoEvent.telhadoId(), relatoEvent.casaId(), relatoEvent.textoRelato());
                    }
                }

                // 4.4 Publicar Encerramento do Período (periodo.encerrado)
                System.out.println("  --------------------------------------------------");
                System.out.printf("  [FECHO] A publicar periodo.encerrado (%s)...%n", periodoId);
                publisher.publishPeriodoEncerrado(new PeriodoEncerradoEvent(periodoId, timestamp), "fecho_" + periodoId);

                // 4.5 Despejar Medições Atrasadas Retidas no Gateway (Cenário de Robustez)
                List<Object> atrasadas = delayedBuffer.flush();
                if (!atrasadas.isEmpty()) {
                    System.out.printf("  [GATEWAY FALHA DE REDE] A libertar %d medições atrasadas APÓS o fecho do período %s:%n", 
                            atrasadas.size(), periodoId);

                    for (Object obj : atrasadas) {
                        if (obj instanceof ConsumoMedidoEvent c) {
                            publisher.publishConsumo(c, "atrasada_consumo_" + c.casaId() + "_" + periodoId);
                            System.out.printf("    -> Consumo atrasado entregue para %s: %.2f kW (deve ser marcado com atrasada=1)%n", 
                                    c.casaId(), c.valorKw());
                        } else if (obj instanceof ProducaoMedidaEvent p) {
                            publisher.publishProducao(p, "atrasada_producao_" + p.telhadoId() + "_" + periodoId);
                            System.out.printf("    -> Produção atrasada entregue para %s: %.2f kW (deve ser marcado com atrasada=1)%n", 
                                    p.telhadoId(), p.valorKw());
                        }
                    }
                }

                System.out.printf(">>> Período %s concluído! A aguardar %d ms antes do próximo... <<<%n", periodoId, pausaMs);
                Thread.sleep(pausaMs);
            }

            publisher.close();
            System.out.println("\n====================================================================");
            System.out.println("          SIMULAÇÃO DO CENÁRIO CONCLUÍDA COM SUCESSO!               ");
            System.out.println("====================================================================");

        } catch (Exception e) {
            logger.error("Erro durante execução do simulador: {}", e.getMessage(), e);
        }
    }
}

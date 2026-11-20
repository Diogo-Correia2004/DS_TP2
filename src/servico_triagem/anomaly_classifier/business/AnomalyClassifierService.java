package servico_triagem.anomaly_classifier.business;

import eventos.AnomaliaClassificadaEvent;
import eventos.ProducaoAnomalaEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import servico_triagem.anomaly_classifier.ai.ModelInterface;
import servico_triagem.anomaly_classifier.messaging.ClassifiedAnomalyPublisher;
import servico_triagem.decision_register.business.DecisionRegisterService;
import servico_triagem.decision_register.persistence.DecisionRecord;
import servico_triagem.read_model.business.ReadModelService;

import java.io.IOException;

/**
 * Serviço central de triagem inteligente de anomalias.
 * Coordena a consulta à vista de leitura CQRS, chamada ao LLM (com isolamento de dados),
 * validação estrita, fallback determinístico, auditoria obrigatória e publicação do resultado final.
 */
public class AnomalyClassifierService {

    private static final Logger logger = LoggerFactory.getLogger(AnomalyClassifierService.class);

    private final ReadModelService readModelService;
    private final ModelInterface modelClient;
    private final ContextBuilder contextBuilder;
    private final ModelResponseValidator validator;
    private final DeterministicFallbackPolicy fallbackPolicy;
    private final DecisionRegisterService decisionRegisterService;
    private final ClassifiedAnomalyPublisher publisher;

    public AnomalyClassifierService(
            ReadModelService readModelService,
            ModelInterface modelClient,
            ContextBuilder contextBuilder,
            ModelResponseValidator validator,
            DeterministicFallbackPolicy fallbackPolicy,
            DecisionRegisterService decisionRegisterService,
            ClassifiedAnomalyPublisher publisher
    ) {
        this.readModelService = readModelService;
        this.modelClient = modelClient;
        this.contextBuilder = contextBuilder;
        this.validator = validator;
        this.fallbackPolicy = fallbackPolicy;
        this.decisionRegisterService = decisionRegisterService;
        this.publisher = publisher;
    }

    public synchronized AnomaliaClassificadaEvent processAnomaly(ProducaoAnomalaEvent event, String eventId) throws IOException {
        if (event == null) return null;

        logger.info("[TRIAGEM] A iniciar diagnóstico para anomalia do telhado {} (Rua {}, Período {})",
                event.telhadoId(), event.ruaId(), event.periodoId());

        // 1. Montar contexto de dados e prompt seguro
        String systemPrompt = contextBuilder.getSystemPrompt();
        String userPrompt = contextBuilder.buildUserPrompt(event);
        String auditContextJson = contextBuilder.buildAuditContextJson(event);
        String textoRelato = readModelService.obterUltimoRelato(event.telhadoId());

        String rawLlmResponse = null;
        String causaFinal;
        String justificacaoFinal;

        // 2. Tentar classificação via Modelo de Linguagem (IA)
        try {
            rawLlmResponse = modelClient.generate(systemPrompt, userPrompt);
            ModelResponseValidator.DiagnosticResult diagnostic = validator.validate(rawLlmResponse);

            causaFinal = diagnostic.causa();
            justificacaoFinal = diagnostic.justificacao();

            // Registar auditoria de sucesso da IA
            decisionRegisterService.registarDecisaoIA(
                    event.telhadoId(),
                    event.ruaId(),
                    event.periodoId(),
                    auditContextJson,
                    rawLlmResponse,
                    causaFinal,
                    justificacaoFinal
            );

            logger.info("[TRIAGEM: SUCESSO IA] Diagnóstico: Causa='{}', Justificação='{}'", causaFinal, justificacaoFinal);

        } catch (Exception e) {
            // 3. Ativação Automática do Fallback Determinístico sem IA
            String motivoFalha = e.getClass().getSimpleName() + ": " + e.getMessage();
            logger.warn("[TRIAGEM: FALHA IA -> ATIVAR FALLBACK] Erro no modelo: {}. A acionar salvaguarda.", motivoFalha);

            DeterministicFallbackPolicy.FallbackResult fallback = fallbackPolicy.evaluate(textoRelato, motivoFalha);
            causaFinal = fallback.causa();
            justificacaoFinal = fallback.justificacao();

            // Registar auditoria da decisão por Fallback
            if (DecisionRecord.ORIGEM_FALLBACK_KEYWORDS.equals(fallback.origemDecisao())) {
                decisionRegisterService.registarDecisaoFallbackKeywords(
                        event.telhadoId(),
                        event.ruaId(),
                        event.periodoId(),
                        auditContextJson,
                        rawLlmResponse,
                        fallback.motivoFallback(),
                        causaFinal,
                        justificacaoFinal
                );
            } else {
                decisionRegisterService.registarDecisaoFallbackOmissao(
                        event.telhadoId(),
                        event.ruaId(),
                        event.periodoId(),
                        auditContextJson,
                        rawLlmResponse,
                        fallback.motivoFallback(),
                        justificacaoFinal
                );
            }
        }

        // 4. Criar evento final de anomalia classificada
        AnomaliaClassificadaEvent classificadaEvent = new AnomaliaClassificadaEvent(
                event.telhadoId(),
                event.periodoId(),
                causaFinal,
                justificacaoFinal
        );

        // 5. Publicar no RabbitMQ para consumo do ActionDispatcher
        if (publisher != null) {
            publisher.publish(classificadaEvent);
        }

        return classificadaEvent;
    }
}

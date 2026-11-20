package servico_triagem.decision_register.business;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import servico_triagem.decision_register.persistence.DecisionRecord;
import servico_triagem.decision_register.persistence.DecisionRegisterRepository;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Serviço responsável por coordenar o registo das decisões de classificação
 * e respetiva informação de auditoria e rastreabilidade no Serviço de Triagem.
 *
 * Em conformidade com o ARCHITECTURE.md (seção 2.3) e com a Regra 3 do enunciado.
 */
public class DecisionRegisterService {

    private static final Logger logger = LoggerFactory.getLogger(DecisionRegisterService.class);
    private final DecisionRegisterRepository repository;

    public DecisionRegisterService(DecisionRegisterRepository repository) {
        this.repository = Objects.requireNonNull(repository, "repository não pode ser nulo");
    }

    /**
     * Regista uma decisão de classificação obtida através do modelo de linguagem (IA).
     */
    public DecisionRecord registarDecisaoIA(
            String telhadoId,
            String ruaId,
            String periodoId,
            String contextoEnviadoJson,
            String respostaBrutaLlm,
            String causaFinal,
            String justificacaoFinal
    ) {
        DecisionRecord record = new DecisionRecord(
                null,
                telhadoId,
                ruaId,
                periodoId,
                contextoEnviadoJson,
                respostaBrutaLlm,
                DecisionRecord.ORIGEM_IA,
                null,
                causaFinal,
                justificacaoFinal,
                Instant.now().toString()
        );

        long id = repository.salvarDecisao(record);
        logger.info("[AUDITORIA TRIAGEM] Decisão por IA registada para telhado {} (Causa: '{}', ID: {})",
                telhadoId, causaFinal, id);

        return withId(record, id);
    }

    /**
     * Regista uma decisão tomada pelo mecanismo de fallback por palavras-chave (quando a IA falhou/timeout).
     */
    public DecisionRecord registarDecisaoFallbackKeywords(
            String telhadoId,
            String ruaId,
            String periodoId,
            String contextoEnviadoJson,
            String respostaBrutaLlm,
            String motivoFallback,
            String causaFinal,
            String justificacaoFinal
    ) {
        DecisionRecord record = new DecisionRecord(
                null,
                telhadoId,
                ruaId,
                periodoId,
                contextoEnviadoJson,
                respostaBrutaLlm,
                DecisionRecord.ORIGEM_FALLBACK_KEYWORDS,
                motivoFallback,
                causaFinal,
                justificacaoFinal,
                Instant.now().toString()
        );

        long id = repository.salvarDecisao(record);
        logger.warn("[AUDITORIA TRIAGEM] Fallback por palavras-chave registado para telhado {} (Causa: '{}', Motivo: '{}', ID: {})",
                telhadoId, causaFinal, motivoFallback, id);

        return withId(record, id);
    }

    /**
     * Regista uma decisão tomada pelo mecanismo de fallback por omissão ('avaria'),
     * perante falha total da IA ou ausência de termos claros no relato.
     */
    public DecisionRecord registarDecisaoFallbackOmissao(
            String telhadoId,
            String ruaId,
            String periodoId,
            String contextoEnviadoJson,
            String respostaBrutaLlm,
            String motivoFallback,
            String justificacaoFinal
    ) {
        DecisionRecord record = new DecisionRecord(
                null,
                telhadoId,
                ruaId,
                periodoId,
                contextoEnviadoJson,
                respostaBrutaLlm,
                DecisionRecord.ORIGEM_FALLBACK_OMISSAO,
                motivoFallback,
                DecisionRecord.CAUSA_AVARIA, // Na dúvida ou omissão, a causa é obrigatoriamente 'avaria'
                justificacaoFinal,
                Instant.now().toString()
        );

        long id = repository.salvarDecisao(record);
        logger.warn("[AUDITORIA TRIAGEM] Fallback por omissão ('avaria') registado para telhado {} (Motivo: '{}', ID: {})",
                telhadoId, motivoFallback, id);

        return withId(record, id);
    }

    /**
     * Consulta as decisões associadas a um telhado.
     */
    public List<DecisionRecord> listarDecisoesPorTelhado(String telhadoId) {
        return repository.listarDecisoesPorTelhado(telhadoId);
    }

    /**
     * Alias para listarDecisoesPorTelhado para conveniência de consulta e testes.
     */
    public List<DecisionRecord> obterHistoricoDecisoes(String telhadoId) {
        return listarDecisoesPorTelhado(telhadoId);
    }

    /**
     * Consulta a última decisão de um telhado.
     */
    public Optional<DecisionRecord> obterUltimaDecisao(String telhadoId) {
        return repository.obterUltimaDecisao(telhadoId);
    }

    /**
     * Conta decisões por origem (para métricas e avaliações).
     */
    public int contarDecisoesPorOrigem(String origem) {
        return repository.contarDecisoesPorOrigem(origem);
    }

    public DecisionRegisterRepository getRepository() {
        return repository;
    }

    private DecisionRecord withId(DecisionRecord r, long id) {
        return new DecisionRecord(
                id,
                r.telhadoId(),
                r.ruaId(),
                r.periodoId(),
                r.contextoEnviadoJson(),
                r.respostaBrutaLlm(),
                r.origemDecisao(),
                r.motivoFallback(),
                r.causaFinal(),
                r.justificacaoFinal(),
                r.registadoEm()
        );
    }
}

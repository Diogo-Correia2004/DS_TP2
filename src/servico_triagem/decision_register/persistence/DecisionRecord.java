package servico_triagem.decision_register.persistence;

/**
 * Representa um registo de auditoria de uma decisão tomada no processo de triagem.
 * Mapeia diretamente para a tabela 'auditoria_triagem' da base de dados de triagem.
 */
public record DecisionRecord(
        Long id,
        String telhadoId,
        String ruaId,
        String periodoId,
        String contextoEnviadoJson,
        String respostaBrutaLlm,
        String origemDecisao,
        String motivoFallback,
        String causaFinal,
        String justificacaoFinal,
        String registadoEm
) {
    public static final String ORIGEM_IA = "IA";
    public static final String ORIGEM_FALLBACK_KEYWORDS = "FALLBACK_KEYWORDS";
    public static final String ORIGEM_FALLBACK_OMISSAO = "FALLBACK_OMISSAO";

    public static final String CAUSA_SOMBRA = "sombra";
    public static final String CAUSA_SUJIDADE = "sujidade";
    public static final String CAUSA_AVARIA = "avaria";
}

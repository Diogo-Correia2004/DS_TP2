package servico_triagem.anomaly_classifier.business;

import eventos.AnomaliaClassificadaEvent;
import servico_triagem.decision_register.persistence.DecisionRecord;

import java.util.List;

/**
 * Aplica a regra determinística sem IA (Fallback), garantindo a resiliência do sistema
 * perante timeouts, erros de rede ou respostas JSON inválidas do modelo de linguagem.
 *
 * Conforme o ARCHITECTURE.md (seção 3):
 * 1. Análise heurística por palavras-chave no relato:
 *    - Termos de resíduos ("folha", "pó", "sujo", "limpar") -> causa 'sujidade'
 *    - Termos de estruturas físicas ("andaime", "obra", "toldo", "grua", "prédio", "sombra") -> causa 'sombra'
 * 2. Atribuição por Omissão ('avaria'):
 *    - Perante dúvida, relato inconclusivo ou indisponibilidade total, assume obrigatoriamente 'avaria'
 *      para garantir que o painel é inspecionado pelos técnicos da cooperativa.
 */
public class DeterministicFallbackPolicy {

    public record FallbackResult(
            String causa,
            String justificacao,
            String origemDecisao,
            String motivoFallback
    ) {}

    private static final List<String> TERMOS_SUJIDADE = List.of(
            "folha", "folhas", "po", "pó", "poeira", "sujo", "suja", "sujidade", "limpar", "limpeza", "terra", "areia"
    );

    private static final List<String> TERMOS_SOMBRA = List.of(
            "andaime", "obra", "obras", "toldo", "grua", "predio", "prédio", "sombra", "arvore", "árvore", "edificio"
    );

    public FallbackResult evaluate(String textoRelato, String motivoErro) {
        String motivo = (motivoErro != null && !motivoErro.isBlank()) ? motivoErro : "FALHA_IA";

        if (textoRelato != null && !textoRelato.isBlank()) {
            String normalized = normalizarTexto(textoRelato);

            // 1. Verificar termos de sujidade
            for (String termo : TERMOS_SUJIDADE) {
                if (normalized.contains(termo)) {
                    return new FallbackResult(
                            AnomaliaClassificadaEvent.CAUSA_SUJIDADE,
                            "Diagnóstico por Fallback (termo '" + termo + "' detetado no relato): " + textoRelato,
                            DecisionRecord.ORIGEM_FALLBACK_KEYWORDS,
                            motivo
                    );
                }
            }

            // 2. Verificar termos de sombra
            for (String termo : TERMOS_SOMBRA) {
                if (normalized.contains(termo)) {
                    return new FallbackResult(
                            AnomaliaClassificadaEvent.CAUSA_SOMBRA,
                            "Diagnóstico por Fallback (termo '" + termo + "' detetado no relato): " + textoRelato,
                            DecisionRecord.ORIGEM_FALLBACK_KEYWORDS,
                            motivo
                    );
                }
            }
        }

        // 3. Atribuição obrigatória por omissão: 'avaria'
        return new FallbackResult(
                AnomaliaClassificadaEvent.CAUSA_AVARIA,
                "Diagnóstico por Omissão (Fallback): Falha na IA/relato inconclusivo. Assumida avaria para salvaguarda operacional.",
                DecisionRecord.ORIGEM_FALLBACK_OMISSAO,
                motivo
        );
    }

    private String normalizarTexto(String texto) {
        return texto.toLowerCase()
                .replace("á", "a").replace("à", "a").replace("ã", "a").replace("â", "a")
                .replace("é", "e").replace("ê", "e")
                .replace("í", "i")
                .replace("ó", "o").replace("õ", "o").replace("ô", "o")
                .replace("ú", "u")
                .replace("ç", "c");
    }
}

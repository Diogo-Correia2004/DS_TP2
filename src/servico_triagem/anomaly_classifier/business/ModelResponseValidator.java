package servico_triagem.anomaly_classifier.business;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import eventos.AnomaliaClassificadaEvent;

import java.util.Set;

/**
 * Validador estrito da resposta JSON devolvida pelo modelo de linguagem.
 * Exige conformidade absoluta com o esquema: {"causa": "sombra | sujidade | avaria", "justificacao": "..."}
 */
public class ModelResponseValidator {

    private static final ObjectMapper mapper = new ObjectMapper();
    private static final Set<String> CAUSAS_VALIDAS = Set.of(
            AnomaliaClassificadaEvent.CAUSA_SOMBRA,
            AnomaliaClassificadaEvent.CAUSA_SUJIDADE,
            AnomaliaClassificadaEvent.CAUSA_AVARIA
    );

    public record DiagnosticResult(String causa, String justificacao) {}

    /**
     * Valida e extrai o diagnóstico a partir do texto bruto da IA.
     * @param rawText Texto retornado pelo modelo
     * @return DiagnosticResult válido
     * @throws IllegalArgumentException se o JSON for inválido, malformado ou contiver causa não permitida
     */
    public DiagnosticResult validate(String rawText) {
        if (rawText == null || rawText.isBlank()) {
            throw new IllegalArgumentException("A resposta do modelo de IA está vazia.");
        }

        // Limpar possíveis blocos markdown ```json ... ``` que o LLM possa ter incluído
        String cleanJson = stripMarkdownFences(rawText.trim());

        JsonNode root;
        try {
            root = mapper.readTree(cleanJson);
        } catch (Exception e) {
            throw new IllegalArgumentException("Resposta do modelo não é JSON válido: " + e.getMessage(), e);
        }

        if (!root.isObject()) {
            throw new IllegalArgumentException("A resposta do modelo deve ser um objeto JSON.");
        }

        if (!root.hasNonNull("causa") || !root.hasNonNull("justificacao")) {
            throw new IllegalArgumentException("Esquema JSON incompleto. Faltam os campos obrigatórios 'causa' ou 'justificacao'.");
        }

        String causa = root.get("causa").asText().trim().toLowerCase();
        String justificacao = root.get("justificacao").asText().trim();

        if (!CAUSAS_VALIDAS.contains(causa)) {
            throw new IllegalArgumentException("Causa inválida '" + causa + "'. As causas permitidas são estritamente: " + CAUSAS_VALIDAS);
        }

        if (justificacao.isBlank()) {
            throw new IllegalArgumentException("O campo 'justificacao' não pode estar em branco.");
        }

        return new DiagnosticResult(causa, justificacao);
    }

    private String stripMarkdownFences(String text) {
        if (text.startsWith("```")) {
            int firstNewline = text.indexOf('\n');
            if (firstNewline != -1) {
                text = text.substring(firstNewline + 1);
            }
            if (text.endsWith("```")) {
                text = text.substring(0, text.length() - 3);
            }
        }
        return text.trim();
    }
}

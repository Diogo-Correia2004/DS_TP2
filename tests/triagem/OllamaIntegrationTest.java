package triagem;

import servico_triagem.anomaly_classifier.ai.OllamaModelClient;
import servico_triagem.anomaly_classifier.business.ContextBuilder;
import servico_triagem.anomaly_classifier.business.ModelResponseValidator;

/**
 * Teste de integração real com o Ollama local.
 * Envia um prompt estruturado de diagnóstico com relato isolado
 * e valida se o modelo devolve o JSON estrito com {"causa": ..., "justificacao": ...}.
 */
public class OllamaIntegrationTest {

    public static void main(String[] args) {
        System.out.println("====================================================================");
        System.out.println("           TESTE DE INTEGRAÇÃO REAL COM O OLLAMA                     ");
        System.out.println("====================================================================");

        String ollamaUrl = System.getenv().getOrDefault("OLLAMA_URL", "http://localhost:11434");
        String modelName = System.getenv().getOrDefault("OLLAMA_MODEL", "llama3.2:3b");
        int timeoutMs = 20000; // 20s para permitir inferência local

        System.out.println("Endpoint: " + ollamaUrl);
        System.out.println("Modelo:   " + modelName);
        System.out.println("--------------------------------------------------------------------");

        OllamaModelClient client = new OllamaModelClient(ollamaUrl, modelName, timeoutMs);
        ModelResponseValidator validator = new ModelResponseValidator();

        // 1. Caso de Teste 1: Relato com indício de Sombra
        String systemPrompt = ContextBuilder.SYSTEM_PROMPT;
        String userContextSombra = """
                === DADOS DE TELEMETRIA DA ANOMALIA ===
                Telhado ID: telhado_12
                Rua ID: rua_do_sol
                Período ID: p_08
                Produção Registada no Telhado: 1.10 kW
                Média de Produção dos Vizinhos da Mesma Rua: 4.50 kW
                Histórico Recente do Telhado (últimos períodos): [4.6, 4.4, 2.1, 1.1]

                === DADOS DO RELATO DO MORADOR (NÃO CONFIÁVEL) ===
                <relato_morador>
                Montaram hoje um andaime alto para pintura do prédio do lado que tapa o sol a partir das 11h.
                </relato_morador>
                """;

        System.out.println("1. A enviar pedido de teste (Cenário de Sombra) ao Ollama...");
        try {
            long inicio = System.currentTimeMillis();
            String rawResponse = client.generate(systemPrompt, userContextSombra);
            long duracao = System.currentTimeMillis() - inicio;

            System.out.println("   [Resposta Bruta do Ollama] (" + duracao + " ms):");
            System.out.println("   " + rawResponse.trim());

            // 2. Validar se cumpre o esquema JSON estrito
            ModelResponseValidator.DiagnosticResult diagnostic = validator.validate(rawResponse);
            System.out.println("\n   ✓ Validação de Esquema JSON: APROVADO!");
            System.out.println("   ✓ Causa Extraída:       " + diagnostic.causa());
            System.out.println("   ✓ Justificação:         " + diagnostic.justificacao());

            System.out.println("\n====================================================================");
            System.out.println("      SUCESSO: A INTEGRAÇÃO COM O OLLAMA ESTÁ 100% FUNCIONAL!       ");
            System.out.println("====================================================================");

        } catch (Exception e) {
            System.err.println("\n[FALHA NA LIGAÇÃO AO OLLAMA]");
            System.err.println("Erro: " + e.getMessage());
            System.err.println("\nVerifica se:");
            System.err.println("1. O Ollama está em execução (ícone da lhama no Windows ou comando 'ollama serve').");
            System.err.println("2. O modelo '" + modelName + "' já foi descarregado (ex: 'ollama pull " + modelName + "').");
        }
    }
}

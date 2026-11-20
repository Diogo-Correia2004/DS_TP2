package servico_triagem.anomaly_classifier.ai;

/**
 * Interface que abstrai a comunicação com o modelo de linguagem (LLM).
 * Permite desacoplar o Serviço de Triagem do fornecedor concreto de IA e possibilita
 * a injeção de FakeModelClient para testes automatizados rápidos, determinísticos e offline.
 */
public interface ModelInterface {

    /**
     * Envia o prompt de sistema e o contexto para o modelo de linguagem.
     *
     * @param systemPrompt Instruções do sistema e vocabulário permitido
     * @param userContext Dados estruturados da anomalia (histórico, vizinhos e relato isolado)
     * @return Resposta em texto bruto devolvida pelo modelo (espera-se formato JSON)
     * @throws Exception Se ocorrer timeout, erro de rede ou indisponibilidade do modelo
     */
    String generate(String systemPrompt, String userContext) throws Exception;

    /**
     * Devolve o nome ou identificador do modelo em utilização.
     */
    String getModelName();
}

package servico_operacional.anomaly_detector.domain;

import java.util.Collection;

/**
 * Define os critérios e regras de deteção de anomalias sem recurso a inteligência artificial,
 * conforme o ARCHITECTURE.md (seção 1.2 e US4) e o PDF (seção 3.1):
 *
 * 1. Ao receber periodo.encerrado, compara cada telhado com a média simples dos vizinhos
 *    com valor recebido (só se forem pelo menos 3).
 * 2. Se a produção do telhado estiver 40% ou mais abaixo (igual ou inferior a 60% da média),
 *    publica producao.anomala.
 * 3. Se a rua inteira baixar (quebra generalizada / produção noturna ou insignificante),
 *    não há anomalia.
 */
public class AnomalyThresholdPolicy {

    public static final int DEFAULT_MIN_NEIGHBORS = 3;
    public static final double DEFAULT_ANOMALY_PERCENTAGE_DROP = 0.40; // 40% abaixo
    public static final double DEFAULT_MAX_ALLOWED_RATIO = 0.60;       // <= 60% da média
    public static final double DEFAULT_STREET_MIN_SIGNIFICANT_KW = 0.05; // Limiar de inatividade da rua

    private final int minNeighbors;
    private final double maxAllowedRatio;
    private final double streetMinSignificantKw;

    public AnomalyThresholdPolicy() {
        this(DEFAULT_MIN_NEIGHBORS, DEFAULT_MAX_ALLOWED_RATIO, DEFAULT_STREET_MIN_SIGNIFICANT_KW);
    }

    public AnomalyThresholdPolicy(int minNeighbors, double maxAllowedRatio, double streetMinSignificantKw) {
        this.minNeighbors = minNeighbors;
        this.maxAllowedRatio = maxAllowedRatio;
        this.streetMinSignificantKw = streetMinSignificantKw;
    }

    public int getMinNeighbors() {
        return minNeighbors;
    }

    public double getMaxAllowedRatio() {
        return maxAllowedRatio;
    }

    /**
     * Avalia a produção de um telhado perante as medições dos vizinhos na mesma rua.
     *
     * @param telhadoId Identificador do telhado em avaliação
     * @param ruaId Identificador da rua
     * @param periodoId Identificador do período de 15 minutos
     * @param producaoTelhadoKw Produção medida para o telhado em kW
     * @param producoesVizinhos Coleção com os valores de produção (em kW) dos vizinhos da mesma rua com medição válida
     * @return AnomalyEvaluationResult detalhando o veredicto da política
     */
    public AnomalyEvaluationResult avaliar(
            String telhadoId,
            String ruaId,
            String periodoId,
            double producaoTelhadoKw,
            Collection<Double> producoesVizinhos
    ) {
        int totalVizinhos = (producoesVizinhos != null) ? producoesVizinhos.size() : 0;

        // Regra 1: Requer pelo menos 3 vizinhos com medições válidas
        if (totalVizinhos < minNeighbors) {
            return AnomalyEvaluationResult.semAnomalia(
                    telhadoId,
                    ruaId,
                    periodoId,
                    producaoTelhadoKw,
                    0.0,
                    totalVizinhos,
                    "Insuficiência de vizinhos com medição recebida (mínimo: " + minNeighbors + ", recebidos: " + totalVizinhos + ")"
            );
        }

        // Regra 2: Calcular média simples dos vizinhos
        double somaVizinhos = 0.0;
        for (Double val : producoesVizinhos) {
            if (val != null) {
                somaVizinhos += val;
            }
        }
        double mediaVizinhos = somaVizinhos / totalVizinhos;

        // Regra 3: Se a rua inteira baixar (ex.: noite ou produção insignificante), não há anomalia
        if (mediaVizinhos <= streetMinSignificantKw && producaoTelhadoKw <= streetMinSignificantKw) {
            return AnomalyEvaluationResult.semAnomalia(
                    telhadoId,
                    ruaId,
                    periodoId,
                    producaoTelhadoKw,
                    mediaVizinhos,
                    totalVizinhos,
                    "Rua inteira com quebra generalizada ou sem produção significativa (média dos vizinhos: "
                            + String.format("%.2f", mediaVizinhos) + " kW)"
            );
        }

        // Regra 4: Limiar de 40% abaixo (<= 60% da média de referência)
        double limiteAnomalia = mediaVizinhos * maxAllowedRatio;

        // Tolerância para arredondamentos em ponto flutuante
        if (producaoTelhadoKw <= limiteAnomalia + 1e-6) {
            return AnomalyEvaluationResult.anomalia(
                    telhadoId,
                    ruaId,
                    periodoId,
                    producaoTelhadoKw,
                    mediaVizinhos,
                    totalVizinhos
            );
        }

        return AnomalyEvaluationResult.semAnomalia(
                telhadoId,
                ruaId,
                periodoId,
                producaoTelhadoKw,
                mediaVizinhos,
                totalVizinhos,
                "Produção dentro do intervalo normal face aos vizinhos da rua"
        );
    }
}

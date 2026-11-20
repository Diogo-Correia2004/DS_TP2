package servico_operacional.balance_calculator.business;

/**
 * Avalia o estado de excedente energético e determina se houve transição.
 * Regra: Existe excedente quando saldo_kw > 0.
 */
public class SurplusStateEvaluator {

    public enum SurplusTransition {
        NENHUMA,
        INICIADO,
        TERMINADO
    }

    public static boolean hasSurplus(double saldoKw) {
        return saldoKw > 0.0;
    }

    /**
     * Determina se houve transição entre o período anterior e o atual.
     * @param anteriorTeveExcedente null se for o primeiro período histórico registado
     * @param atualTemExcedente true se saldo atual > 0
     * @return SurplusTransition indicando se iniciou, terminou ou não mudou
     */
    public SurplusTransition evaluateTransition(Boolean anteriorTeveExcedente, boolean atualTemExcedente) {
        if (anteriorTeveExcedente == null) {
            // Primeiro período avaliado: se tem excedente, inicia; caso contrário nenhuma transição
            return atualTemExcedente ? SurplusTransition.INICIADO : SurplusTransition.NENHUMA;
        }

        if (!anteriorTeveExcedente && atualTemExcedente) {
            return SurplusTransition.INICIADO;
        } else if (anteriorTeveExcedente && !atualTemExcedente) {
            return SurplusTransition.TERMINADO;
        }

        return SurplusTransition.NENHUMA;
    }
}

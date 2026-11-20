package servico_operacional.action_dispatcher.business;

import eventos.AnomaliaClassificadaEvent;

/**
 * Define e aplica as regras determinísticas do ActionDispatcher com base na causa diagnosticada.
 */
public class ActionRulePolicy {

    public enum ActionType {
        NOTIFICACAO_LIMPEZA_MEMBRO,
        INTERVENCAO_GESTOR,
        IGNORAR
    }

    /**
     * Determina a ação correspondente para uma causa diagnosticada.
     * - "sujidade" -> NOTIFICACAO_LIMPEZA_MEMBRO
     * - "avaria"   -> INTERVENCAO_GESTOR
     * - "sombra"   -> IGNORAR (nenhuma ação operacional necessária)
     */
    public ActionType evaluate(String causa) {
        if (causa == null) {
            return ActionType.INTERVENCAO_GESTOR; // Regra defensiva
        }

        return switch (causa.trim().toLowerCase()) {
            case AnomaliaClassificadaEvent.CAUSA_SUJIDADE -> ActionType.NOTIFICACAO_LIMPEZA_MEMBRO;
            case AnomaliaClassificadaEvent.CAUSA_AVARIA -> ActionType.INTERVENCAO_GESTOR;
            case AnomaliaClassificadaEvent.CAUSA_SOMBRA -> ActionType.IGNORAR;
            default -> ActionType.INTERVENCAO_GESTOR;
        };
    }
}

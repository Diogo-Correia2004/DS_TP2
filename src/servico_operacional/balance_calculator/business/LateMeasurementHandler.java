package servico_operacional.balance_calculator.business;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import servico_operacional.balance_calculator.persistence.BalanceRepository;

import java.sql.SQLException;

/**
 * Responsável por detetar e tratar medições que chegam após o fecho do período.
 * Conforme o cenário de Robustez: medições atrasadas são guardadas para auditoria,
 * mas NUNCA afetam o saldo nem os cálculos de períodos já encerrados.
 */
public class LateMeasurementHandler {

    private static final Logger logger = LoggerFactory.getLogger(LateMeasurementHandler.class);
    private final BalanceRepository repository;

    public LateMeasurementHandler(BalanceRepository repository) {
        this.repository = repository;
    }

    public boolean handleConsumo(String eventoId, String casaId, String periodoId, double valorKw) throws SQLException {
        boolean periodClosed = repository.isPeriodClosed(periodoId);
        if (periodClosed) {
            logger.warn("[AUDITORIA] Medição de consumo ATRASADA recebida para casa {} no período FECHADO {}. Valor: {} kW.",
                    casaId, periodoId, valorKw);
        }

        return repository.saveMedicaoConsumo(eventoId, casaId, periodoId, valorKw, periodClosed);
    }

    public boolean handleProducao(String eventoId, String telhadoId, String ruaId, String periodoId, double valorKw) throws SQLException {
        boolean periodClosed = repository.isPeriodClosed(periodoId);
        if (periodClosed) {
            logger.warn("[AUDITORIA] Medição de produção ATRASADA recebida para telhado {} na rua {} no período FECHADO {}. Valor: {} kW.",
                    telhadoId, ruaId, periodoId, valorKw);
        }

        return repository.saveMedicaoProducao(eventoId, telhadoId, ruaId, periodoId, valorKw, periodClosed);
    }
}

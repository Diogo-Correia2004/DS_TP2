package servico_operacional.panel_excedent.business;

import eventos.ExcedenteIniciadoEvent;
import eventos.ExcedenteTerminadoEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import servico_operacional.panel_excedent.persistence.SurplusPanelRepository;

import java.sql.SQLException;

/**
 * Serviço responsável por manter o painel da comunidade atualizado relativamente
 * ao estado de excedente energético, apresentando visualmente a informação aos membros.
 */
public class SurplusPanelService {

    private static final Logger logger = LoggerFactory.getLogger(SurplusPanelService.class);

    private final SurplusPanelRepository repository;

    public SurplusPanelService(SurplusPanelRepository repository) {
        this.repository = repository;
    }

    public synchronized boolean onExcedenteIniciado(ExcedenteIniciadoEvent event, String eventId) throws SQLException {
        if (event == null) return false;

        String idControlo = (eventId != null && !eventId.isBlank())
                ? eventId
                : "painel_excedente_iniciado_" + event.periodoId();

        if (repository.isEventProcessed(idControlo)) {
            logger.debug("Evento excedente.iniciado já processado para painel (período {}).", event.periodoId());
            return false;
        }

        // 1. Atualizar persistência do painel
        repository.updatePanelState(true, event.periodoId());

        // 2. Apresentação visual no painel / consola
        exibirPainel(true, event.periodoId(), event.saldoKw(), event.timestamp());

        // 3. Registar idempotência
        repository.markEventProcessed(idControlo, ExcedenteIniciadoEvent.ROUTING_KEY);
        return true;
    }

    public synchronized boolean onExcedenteTerminado(ExcedenteTerminadoEvent event, String eventId) throws SQLException {
        if (event == null) return false;

        String idControlo = (eventId != null && !eventId.isBlank())
                ? eventId
                : "painel_excedente_terminado_" + event.periodoId();

        if (repository.isEventProcessed(idControlo)) {
            logger.debug("Evento excedente.terminado já processado para painel (período {}).", event.periodoId());
            return false;
        }

        // 1. Atualizar persistência do painel
        repository.updatePanelState(false, event.periodoId());

        // 2. Apresentação visual no painel / consola
        exibirPainel(false, event.periodoId(), 0.0, event.timestamp());

        // 3. Registar idempotência
        repository.markEventProcessed(idControlo, ExcedenteTerminadoEvent.ROUTING_KEY);
        return true;
    }

    public SurplusPanelRepository.PanelState getCurrentState() throws SQLException {
        return repository.getPanelState();
    }

    private void exibirPainel(boolean temExcedente, String periodoId, double saldoKw, String timestamp) {
        String estadoVisual = temExcedente 
                ? "[ESTADO: EXCEDENTE ATIVO 🟢 | +" + String.format("%.2f", saldoKw) + " kW]" 
                : "[ESTADO: SEM EXCEDENTE 🔴 | Consumo >= Produção]";

        System.out.println("┌──────────────────────────────────────────────────────────────────┐");
        System.out.println("│                     PAINEL DO BAIRRO SOLAR                       │");
        System.out.println("├──────────────────────────────────────────────────────────────────┤");
        System.out.printf( "│  %-64s│%n", estadoVisual);
        System.out.printf( "│  Período: %-25s  Atualizado: %-23s│%n", periodoId, timestamp != null ? timestamp : "agora");
        System.out.println("└──────────────────────────────────────────────────────────────────┘");
    }
}

package servico_triagem.read_model.business;

import eventos.ProducaoMedidaEvent;
import eventos.RelatoRecebidoEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import servico_triagem.read_model.persistence.ReadModelRepository;

import java.util.List;
import java.util.Objects;

/**
 * Serviço responsável por coordenar a atualização da Vista de Leitura (CQRS)
 * com os dados recebidos dos eventos 'producao.medida' e 'relato.recebido'.
 *
 * Fornece a interface de consulta isolada que alimenta a montagem do contexto
 * para a triagem baseada em IA, sem recorrer a chamadas síncronas a outros serviços.
 */
public class ReadModelService {

    private static final Logger logger = LoggerFactory.getLogger(ReadModelService.class);
    private static final int PERIODOS_ULTIMA_HORA = 4;

    private final ReadModelRepository repository;

    public ReadModelService(ReadModelRepository repository) {
        this.repository = Objects.requireNonNull(repository, "repository não pode ser nulo");
    }

    /**
     * Processa o evento producao.medida e atualiza a vista de produção dos telhados.
     *
     * @param event Dados da medição recebida
     * @param eventoId Identificador único do evento (para idempotência)
     * @return true se foi registado; false se for duplicado
     */
    public synchronized boolean processarProducaoMedida(ProducaoMedidaEvent event, String eventoId) {
        if (event == null) return false;

        String idControlo = (eventoId != null && !eventoId.isBlank()) 
                ? eventoId 
                : "cqrs_prod_" + event.telhadoId() + "_" + event.periodoId();

        // 1. Controlo de Idempotência
        if (repository.isEventoProcessado(idControlo)) {
            logger.debug("Evento producao.medida já processado na vista CQRS: {}", idControlo);
            return false;
        }

        // 2. Gravar na vista de leitura
        boolean gravado = repository.salvarProducao(
                idControlo,
                event.telhadoId(),
                event.ruaId(),
                event.periodoId(),
                event.valorKw()
        );

        // 3. Registar evento processado
        repository.marcarEventoProcessado(idControlo, ProducaoMedidaEvent.ROUTING_KEY);
        logger.debug("Produção projetada na vista CQRS: telhado={}, periodo={}, valor={} kW",
                event.telhadoId(), event.periodoId(), event.valorKw());

        return gravado;
    }

    /**
     * Processa o evento relato.recebido e atualiza a vista de relatos dos membros.
     *
     * @param event Dados do relato submetido pelo morador
     * @param eventoId Identificador único do evento
     * @return true se foi registado; false se for duplicado
     */
    public synchronized boolean processarRelatoRecebido(RelatoRecebidoEvent event, String eventoId) {
        if (event == null) return false;

        String idControlo = (eventoId != null && !eventoId.isBlank())
                ? eventoId
                : "cqrs_relato_" + event.telhadoId() + "_" + event.timestamp();

        // 1. Controlo de Idempotência
        if (repository.isEventoProcessado(idControlo)) {
            logger.debug("Evento relato.recebido já processado na vista CQRS: {}", idControlo);
            return false;
        }

        // 2. Gravar na vista de leitura de relatos
        boolean gravado = repository.salvarRelato(
                idControlo,
                event.telhadoId(),
                event.casaId(),
                event.textoRelato(),
                event.timestamp()
        );

        // 3. Registar evento processado
        repository.marcarEventoProcessado(idControlo, RelatoRecebidoEvent.ROUTING_KEY);
        logger.info("Relato do membro da casa {} (telhado {}) projetado na vista CQRS: \"{}\"",
                event.casaId(), event.telhadoId(), event.textoRelato());

        return gravado;
    }

    /**
     * Obtém o histórico de produção do telhado na última hora (4 períodos de 15 minutos).
     */
    public List<Double> obterHistoricoUltimaHora(String telhadoId) {
        return repository.getHistoricoProducaoTelhado(telhadoId, PERIODOS_ULTIMA_HORA);
    }

    /**
     * Obtém a média de produção recente dos telhados vizinhos da mesma rua.
     */
    public double obterMediaVizinhosRecente(String ruaId, String periodoId, String telhadoIdExcluir) {
        return repository.getMediaVizinhosRecente(ruaId, periodoId, telhadoIdExcluir);
    }

    /**
     * Obtém o texto do relato mais recente do membro associado ao telhado.
     */
    public String obterUltimoRelato(String telhadoId) {
        return repository.getUltimoRelatoPorTelhado(telhadoId);
    }

    /**
     * Obtém todos os relatos históricos associados ao telhado.
     */
    public List<String> obterTodosRelatos(String telhadoId) {
        return repository.getRelatosPorTelhado(telhadoId);
    }

    public ReadModelRepository getRepository() {
        return repository;
    }
}

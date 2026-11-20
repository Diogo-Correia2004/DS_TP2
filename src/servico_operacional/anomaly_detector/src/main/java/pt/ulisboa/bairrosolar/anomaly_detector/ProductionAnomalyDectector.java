package pt.ulisboa.bairrosolar.anomaly_detector;

import pt.ulisboa.bairrosolar.anomaly_detector.config.AnomalyDetectorConfig;
import pt.ulisboa.bairrosolar.anomaly_detector.domain.AnomalyThresholdPolicy;
import pt.ulisboa.bairrosolar.anomaly_detector.events.PeriodoEncerradoEvent;
import pt.ulisboa.bairrosolar.anomaly_detector.events.ProducaoAnomalaEvent;
import pt.ulisboa.bairrosolar.anomaly_detector.events.ProducaoMedidaEvent;
import pt.ulisboa.bairrosolar.anomaly_detector.messaging.CapturingEventPublisher;
import pt.ulisboa.bairrosolar.anomaly_detector.messaging.EventPublisher;
import pt.ulisboa.bairrosolar.anomaly_detector.persistence.AnomalyDetectorRepository;
import pt.ulisboa.bairrosolar.anomaly_detector.persistence.InMemoryAnomalyDetectorRepository;
import pt.ulisboa.bairrosolar.anomaly_detector.persistence.SqliteAnomalyDetectorRepository;
import pt.ulisboa.bairrosolar.anomaly_detector.service.AnomalyDetectionService;

import java.util.List;

/**
 * Fachada principal do componente ProductionAnomalyDectector do Serviço Operacional,
 * conforme especificado no ARCHITECTURE.md (seção 1.2) e no enunciado do trabalho.
 *
 * Responsabilidade:
 * - Identificar telhados cuja produção energética seja significativamente inferior
 *   à produção média dos restantes telhados da mesma rua, sem recorrer a inteligência artificial.
 *
 * Subscreve:
 * - producao.medida
 * - periodo.encerrado
 *
 * Publica:
 * - producao.anomala
 */
public class ProductionAnomalyDectector implements AutoCloseable {

    private final AnomalyDetectorConfig config;
    private final AnomalyDetectorRepository repository;
    private final EventPublisher publisher;
    private final AnomalyDetectionService service;
    private AutoCloseable listener;

    /**
     * Construtor com injeção explícita de dependências (ideal para testes unitários e de integração).
     */
    public ProductionAnomalyDectector(
            AnomalyDetectorRepository repository,
            EventPublisher publisher,
            AnomalyThresholdPolicy policy
    ) {
        this.config = new AnomalyDetectorConfig();
        this.repository = repository;
        this.publisher = publisher;
        this.service = new AnomalyDetectionService(repository, publisher, policy);
        this.repository.initSchema();
    }

    /**
     * Construtor em memória por omissão (sem broker externo nem dependência de ficheiro).
     */
    public static ProductionAnomalyDectector createInMemory() {
        return new ProductionAnomalyDectector(
                new InMemoryAnomalyDetectorRepository(),
                new CapturingEventPublisher(),
                new AnomalyThresholdPolicy()
        );
    }

    /**
     * Construtor configurado para SQLite com publisher especificado.
     */
    public static ProductionAnomalyDectector createWithSqlite(String sqlitePath, EventPublisher publisher) {
        return new ProductionAnomalyDectector(
                new SqliteAnomalyDetectorRepository(sqlitePath),
                publisher,
                new AnomalyThresholdPolicy()
        );
    }

    /**
     * Cria e inicializa o componente completo ligado ao RabbitMQ e SQLite,
     * usando a configuração de ambiente.
     */
    public static ProductionAnomalyDectector createProductionInstance(AnomalyDetectorConfig config) {
        AnomalyDetectorRepository repo = new SqliteAnomalyDetectorRepository(config.getSqliteDbPath());
        AnomalyThresholdPolicy policy = new AnomalyThresholdPolicy(
                config.getMinNeighbors(),
                config.getDropPercentage(),
                AnomalyThresholdPolicy.DEFAULT_STREET_MIN_SIGNIFICANT_KW
        );

        EventPublisher pub;
        try {
            Class<?> rabbitPubClass = Class.forName("pt.ulisboa.bairrosolar.anomaly_detector.messaging.RabbitMqEventPublisher");
            pub = (EventPublisher) rabbitPubClass.getConstructor(AnomalyDetectorConfig.class).newInstance(config);
        } catch (Throwable t) {
            System.out.println("[ProductionAnomalyDectector] RabbitMQ indisponível no classpath, usando CapturingEventPublisher: " + t.getMessage());
            pub = new CapturingEventPublisher();
        }

        ProductionAnomalyDectector detector = new ProductionAnomalyDectector(repo, pub, policy);

        // Tentar iniciar consumidor RabbitMQ se as bibliotecas estiverem presentes
        try {
            Class<?> listenerClass = Class.forName("pt.ulisboa.bairrosolar.anomaly_detector.messaging.RabbitMqAnomalyListener");
            Object listenerObj = listenerClass.getConstructor(AnomalyDetectorConfig.class, ProductionAnomalyDectector.class)
                    .newInstance(config, detector);
            listenerClass.getMethod("start").invoke(listenerObj);
            detector.listener = (AutoCloseable) listenerObj;
        } catch (Throwable t) {
            System.out.println("[ProductionAnomalyDectector] Listener RabbitMQ não iniciado automaticamente: " + t.getMessage());
        }

        return detector;
    }

    /**
     * Processa o evento producao.medida.
     *
     * @param event Dados da medição recebida
     * @return true se a medição foi guardada com sucesso; false se foi duplicada ou evento repetido
     */
    public boolean processarProducaoMedida(ProducaoMedidaEvent event) {
        return service.processarProducaoMedida(event);
    }

    /**
     * Processa o evento periodo.encerrado.
     * Desencadeia o cálculo estatístico das anomalias e publica producao.anomala.
     *
     * @param event Dados do encerramento do período
     * @return Lista das anomalias detetadas e publicadas
     */
    public List<ProducaoAnomalaEvent> processarPeriodoEncerrado(PeriodoEncerradoEvent event) {
        return service.processarPeriodoEncerrado(event);
    }

    public AnomalyDetectorRepository getRepository() {
        return repository;
    }

    public EventPublisher getPublisher() {
        return publisher;
    }

    public AnomalyDetectionService getService() {
        return service;
    }

    @Override
    public void close() {
        if (listener != null) {
            try {
                listener.close();
            } catch (Exception ignored) {}
        }
        if (publisher instanceof AutoCloseable ac) {
            try {
                ac.close();
            } catch (Exception ignored) {}
        }
    }
}

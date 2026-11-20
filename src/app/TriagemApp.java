package app;

import com.rabbitmq.client.Channel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import servico_triagem.anomaly_classifier.ai.FakeModelClient;
import servico_triagem.anomaly_classifier.ai.ModelInterface;
import servico_triagem.anomaly_classifier.ai.OllamaModelClient;
import servico_triagem.anomaly_classifier.business.AnomalyClassifierService;
import servico_triagem.anomaly_classifier.business.ContextBuilder;
import servico_triagem.anomaly_classifier.business.DeterministicFallbackPolicy;
import servico_triagem.anomaly_classifier.business.ModelResponseValidator;
import servico_triagem.anomaly_classifier.messaging.AnomalousProductionConsumer;
import servico_triagem.anomaly_classifier.messaging.ClassifiedAnomalyPublisher;
import servico_triagem.decision_register.business.DecisionRegisterService;
import servico_triagem.decision_register.persistence.DecisionRegisterRepository;
import servico_triagem.infrastructure.config.TriageConfig;
import servico_triagem.infrastructure.database.DatabaseManager;
import servico_triagem.infrastructure.messaging.RabbitMQConfiguration;
import servico_triagem.infrastructure.messaging.RabbitMQConnection;
import servico_triagem.read_model.business.ReadModelService;
import servico_triagem.read_model.messaging.ReadModelConsumer;
import servico_triagem.read_model.persistence.ReadModelRepository;

/**
 * Ponto de entrada do Serviço de Triagem (Com IA).
 * Inicializa a SQLite de triagem (CQRS e auditoria), liga-se ao RabbitMQ com retry,
 * configura as filas com prefetch=1 e arranca a vista CQRS e o classificador de anomalias.
 */
public class TriagemApp {

    private static final Logger logger = LoggerFactory.getLogger(TriagemApp.class);

    public static void main(String[] args) {
        System.out.println("====================================================================");
        System.out.println("          BAIRRO SOLAR - SERVIÇO DE TRIAGEM (COM IA)                ");
        System.out.println("====================================================================");

        try {
            // 1. Carregar Configurações
            TriageConfig config = TriageConfig.loadFromEnv();
            logger.info("Configurações carregadas: Broker={}:{}, DB={}, Ollama={}",
                    config.rabbitmqHost(), config.rabbitmqPort(), config.dbPath(), config.ollamaUrl());

            // 2. Inicializar Base de Dados SQLite de Triagem (CQRS + Auditoria)
            DatabaseManager dbManager = new DatabaseManager(config.dbPath());
            logger.info("Base de dados de triagem inicializada em {}", config.dbPath());

            // 3. Ligar ao RabbitMQ
            RabbitMQConnection rabbitConnection = new RabbitMQConnection(config);
            Channel setupChannel = rabbitConnection.createChannel();

            // 4. Configurar Exchange e Filas (com basicQos(1))
            RabbitMQConfiguration mqConfig = new RabbitMQConfiguration(config);
            mqConfig.setupQueuesAndBindings(setupChannel);
            setupChannel.close();

            // 5. Instanciar Vista de Leitura CQRS
            ReadModelRepository readRepo = new ReadModelRepository(dbManager);
            ReadModelService readModelService = new ReadModelService(readRepo);
            ReadModelConsumer readConsumer = new ReadModelConsumer(rabbitConnection, config, readModelService);
            readConsumer.startConsuming();

            // 6. Instanciar DecisionRegister (Auditoria)
            DecisionRegisterRepository decisionRepo = new DecisionRegisterRepository(dbManager);
            DecisionRegisterService decisionService = new DecisionRegisterService(decisionRepo);

            // 7. Instanciar Cliente de IA (Ollama ou FakeModel se USE_FAKE_MODEL=true)
            boolean useFake = Boolean.parseBoolean(System.getenv().getOrDefault("USE_FAKE_MODEL", "false"));
            ModelInterface modelClient;
            if (useFake) {
                logger.info("A utilizar FakeModelClient para testes offline.");
                modelClient = new FakeModelClient("fake-model-local");
            } else {
                logger.info("A utilizar OllamaModelClient (endpoint: {}, modelo: {}).", 
                        config.ollamaUrl(), config.ollamaModel());
                modelClient = new OllamaModelClient(config);
            }

            // 8. Instanciar AnomalyClassifier
            ContextBuilder contextBuilder = new ContextBuilder(readModelService);
            ModelResponseValidator validator = new ModelResponseValidator();
            DeterministicFallbackPolicy fallbackPolicy = new DeterministicFallbackPolicy();
            Channel pubChannel = rabbitConnection.createChannel();
            ClassifiedAnomalyPublisher publisher = new ClassifiedAnomalyPublisher(pubChannel, config.exchangeName());

            AnomalyClassifierService classifierService = new AnomalyClassifierService(
                    readModelService,
                    modelClient,
                    contextBuilder,
                    validator,
                    fallbackPolicy,
                    decisionService,
                    publisher
            );

            Channel classifierSubChannel = rabbitConnection.createChannel();
            AnomalousProductionConsumer anomalyConsumer = new AnomalousProductionConsumer(classifierSubChannel, classifierService);
            anomalyConsumer.startConsuming();

            System.out.println("--------------------------------------------------------------------");
            System.out.println("  ✓ ReadModel (CQRS): escutando producao.medida, relato.recebido");
            System.out.println("  ✓ AnomalyClassifier: escutando producao.anomala [prefetch = 1]");
            System.out.println("  ✓ Provedor de IA ativo: " + modelClient.getModelName());
            System.out.println("  ✓ Regras de Fallback determinístico ativas (sujidade/sombra/avaria)");
            System.out.println("--------------------------------------------------------------------");
            System.out.println("  [TRIAGEM ONLINE] Pressione Ctrl+C para encerrar.");
            System.out.println("====================================================================");

            // Shutdown hook
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                logger.info("A encerrar Serviço de Triagem...");
                try {
                    readConsumer.close();
                    anomalyConsumer.close();
                    rabbitConnection.close();
                } catch (Exception e) {
                    logger.error("Erro durante encerramento: {}", e.getMessage());
                }
                logger.info("Serviço de Triagem encerrado.");
            }));

            Thread.currentThread().join();

        } catch (Exception e) {
            logger.error("Falha fatal no arranque do Serviço de Triagem: {}", e.getMessage(), e);
            System.exit(1);
        }
    }
}

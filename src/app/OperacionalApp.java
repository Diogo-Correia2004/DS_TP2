package app;

import com.rabbitmq.client.Channel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import servico_operacional.action_dispatcher.business.ActionDispatcherService;
import servico_operacional.action_dispatcher.business.ActionRulePolicy;
import servico_operacional.action_dispatcher.messaging.ClassifiedAnomalyConsumer;
import servico_operacional.action_dispatcher.persistence.ActionRepository;
import servico_operacional.anomaly_detector.business.AnomalyDetectionService;
import servico_operacional.anomaly_detector.domain.AnomalyThresholdPolicy;
import servico_operacional.anomaly_detector.messaging.ProductionMeasurementConsumer;
import servico_operacional.anomaly_detector.persistence.AnomalyRepository;
import servico_operacional.balance_calculator.business.BalanceCalculatorService;
import servico_operacional.balance_calculator.business.LateMeasurementHandler;
import servico_operacional.balance_calculator.business.SurplusStateEvaluator;
import servico_operacional.balance_calculator.messaging.BalanceConsumer;
import servico_operacional.balance_calculator.messaging.BalancePublisher;
import servico_operacional.balance_calculator.persistence.BalanceRepository;
import servico_operacional.infrastructure.config.OperationalConfig;
import servico_operacional.infrastructure.database.DatabaseManager;
import servico_operacional.infrastructure.messaging.RabbitMQConfiguration;
import servico_operacional.infrastructure.messaging.RabbitMQConnection;
import servico_operacional.panel_excedent.business.SurplusPanelService;
import servico_operacional.panel_excedent.messaging.SurplusPanelConsumer;
import servico_operacional.panel_excedent.persistence.SurplusPanelRepository;
import servico_operacional.warning_notificator.business.WarningNotificationService;
import servico_operacional.warning_notificator.messaging.SurplusWarningConsumer;

/**
 * Ponto de entrada do Serviço Operacional (Sem IA).
 * Inicializa a persistência SQLite, liga-se ao RabbitMQ com retry,
 * declara as filas/bindings e arranca os 5 consumidores operacionais.
 */
public class OperacionalApp {

    private static final Logger logger = LoggerFactory.getLogger(OperacionalApp.class);

    public static void main(String[] args) {
        System.out.println("====================================================================");
        System.out.println("         BAIRRO SOLAR - SERVIÇO OPERACIONAL (SEM IA)                 ");
        System.out.println("====================================================================");

        try {
            // 1. Carregar Configurações
            OperationalConfig config = OperationalConfig.loadFromEnv();
            logger.info("Configurações carregadas: Broker={}:{}, DB={}", 
                    config.rabbitmqHost(), config.rabbitmqPort(), config.dbPath());

            // 2. Inicializar Base de Dados SQLite Local
            DatabaseManager dbManager = new DatabaseManager(config.dbPath());
            logger.info("Base de dados operacional inicializada com sucesso em {}", config.dbPath());

            // 3. Estabelecer Ligação Resiliente ao RabbitMQ
            RabbitMQConnection rabbitConnection = new RabbitMQConnection(config);
            Channel setupChannel = rabbitConnection.createChannel();

            // 4. Configurar Exchanges e Filas Duráveis
            RabbitMQConfiguration mqConfig = new RabbitMQConfiguration(config);
            mqConfig.setupQueuesAndBindings(setupChannel);
            setupChannel.close();

            // 5. Instanciar e Arrancar os 5 Componentes Operacionais:

            // 5.1 BalanceCalculator
            BalanceRepository balanceRepo = new BalanceRepository(dbManager);
            LateMeasurementHandler lateHandler = new LateMeasurementHandler(balanceRepo);
            SurplusStateEvaluator surplusEvaluator = new SurplusStateEvaluator();
            Channel balancePubChannel = rabbitConnection.createChannel();
            BalancePublisher balancePublisher = new BalancePublisher(balancePubChannel, config.exchangeName());
            BalanceCalculatorService balanceService = new BalanceCalculatorService(balanceRepo, lateHandler, surplusEvaluator, balancePublisher);
            Channel balanceSubChannel = rabbitConnection.createChannel();
            BalanceConsumer balanceConsumer = new BalanceConsumer(balanceSubChannel, balanceService);
            balanceConsumer.startConsuming();

            // 5.2 AnomalyDetector
            AnomalyRepository anomalyRepo = new AnomalyRepository(dbManager);
            AnomalyThresholdPolicy anomalyPolicy = new AnomalyThresholdPolicy();
            AnomalyDetectionService anomalyService = new AnomalyDetectionService(anomalyRepo, anomalyPolicy, null);
            ProductionMeasurementConsumer anomalyConsumer = new ProductionMeasurementConsumer(rabbitConnection, config, anomalyService);
            anomalyConsumer.startConsuming();

            // 5.3 ActionDispatcher
            ActionRepository actionRepo = new ActionRepository(dbManager);
            ActionRulePolicy actionPolicy = new ActionRulePolicy();
            ActionDispatcherService actionService = new ActionDispatcherService(actionRepo, actionPolicy);
            Channel actionChannel = rabbitConnection.createChannel();
            ClassifiedAnomalyConsumer actionConsumer = new ClassifiedAnomalyConsumer(actionChannel, actionService);
            actionConsumer.startConsuming();

            // 5.4 WarningNotificator
            WarningNotificationService warningService = new WarningNotificationService();
            SurplusWarningConsumer warningConsumer = new SurplusWarningConsumer(rabbitConnection, config, warningService);
            warningConsumer.startConsuming();

            // 5.5 PanelExcedent
            SurplusPanelRepository panelRepo = new SurplusPanelRepository(dbManager);
            SurplusPanelService panelService = new SurplusPanelService(panelRepo);
            Channel panelChannel = rabbitConnection.createChannel();
            SurplusPanelConsumer panelConsumer = new SurplusPanelConsumer(panelChannel, panelService);
            panelConsumer.startConsuming();

            System.out.println("--------------------------------------------------------------------");
            System.out.println("  ✓ BalanceCalculator: escutando consumo.medido, producao.medida");
            System.out.println("  ✓ AnomalyDetector: escutando producao.medida, periodo.encerrado");
            System.out.println("  ✓ ActionDispatcher: escutando anomalia.classificada");
            System.out.println("  ✓ WarningNotificator: escutando excedente.iniciado/terminado");
            System.out.println("  ✓ PanelExcedent: escutando excedente.iniciado/terminado");
            System.out.println("--------------------------------------------------------------------");
            System.out.println("  [OPERACIONAL ONLINE] Pressione Ctrl+C para encerrar.");
            System.out.println("====================================================================");

            // Shutdown Hook para fecho gracioso
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                logger.info("A encerrar Serviço Operacional...");
                try {
                    anomalyConsumer.close();
                    warningConsumer.close();
                    panelConsumer.close();
                    rabbitConnection.close();
                } catch (Exception e) {
                    logger.error("Erro durante encerramento: {}", e.getMessage());
                }
                logger.info("Serviço Operacional encerrado.");
            }));

            // Manter a aplicação em execução
            Thread.currentThread().join();

        } catch (Exception e) {
            logger.error("Falha fatal no arranque do Serviço Operacional: {}", e.getMessage(), e);
            System.exit(1);
        }
    }
}

package pt.ulisboa.bairrosolar.anomaly_detector;

import pt.ulisboa.bairrosolar.anomaly_detector.config.AnomalyDetectorConfig;

/**
 * Ponto de entrada (Main) para inicialização em contentor Docker ou execução CLI autónoma.
 */
public class AnomalyDetectorMain {

    public static void main(String[] args) {
        System.out.println("==========================================================");
        System.out.println(" Bairro Solar - ProductionAnomalyDectector (Serviço Operacional)");
        System.out.println("==========================================================");

        AnomalyDetectorConfig config = new AnomalyDetectorConfig();
        System.out.println("RabbitMQ Host: " + config.getRabbitHost() + ":" + config.getRabbitPort());
        System.out.println("RabbitMQ Exchange: " + config.getRabbitExchange());
        System.out.println("RabbitMQ Fila: " + config.getRabbitQueue());
        System.out.println("Base de Dados SQLite: " + config.getSqliteDbPath());
        System.out.println("Limiar de queda (Anomalia): " + (int)(config.getDropPercentage() * 100) + "%");
        System.out.println("Mínimo de vizinhos na rua: " + config.getMinNeighbors());

        try {
            ProductionAnomalyDectector detector = ProductionAnomalyDectector.createProductionInstance(config);

            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                System.out.println("\nA encerrar ProductionAnomalyDectector...");
                detector.close();
                System.out.println("ProductionAnomalyDectector encerrado com sucesso.");
            }));

            System.out.println("Componente pronto e a processar eventos...");
            Thread.currentThread().join();
        } catch (Exception e) {
            System.err.println("Erro na execução do ProductionAnomalyDectector: " + e.getMessage());
            e.printStackTrace();
        }
    }
}

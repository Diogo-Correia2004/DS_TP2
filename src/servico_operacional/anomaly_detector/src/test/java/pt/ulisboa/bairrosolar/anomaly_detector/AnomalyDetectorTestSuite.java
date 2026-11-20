package pt.ulisboa.bairrosolar.anomaly_detector;

/**
 * Runner global para executar toda a bateria de testes do ProductionAnomalyDectector.
 */
public class AnomalyDetectorTestSuite {

    public static void main(String[] args) {
        System.out.println("=====================================================================");
        System.out.println(" BATERIA DE TESTES DO COMPONENTE ProductionAnomalyDectector (Java 21)");
        System.out.println("=====================================================================");

        int totalSuites = 4;
        int passadas = 0;

        try {
            System.out.println("\n[1/4] A executar SimpleJsonTest...");
            SimpleJsonTest.main(new String[0]);
            passadas++;

            System.out.println("\n[2/4] A executar AnomalyThresholdPolicyTest...");
            AnomalyThresholdPolicyTest.main(new String[0]);
            passadas++;

            System.out.println("\n[3/4] A executar ProductionAnomalyDectectorTest...");
            ProductionAnomalyDectectorTest.main(new String[0]);
            passadas++;

            System.out.println("\n[4/4] A executar SqliteRepositoryIntegrationTest...");
            SqliteRepositoryIntegrationTest.main(new String[0]);
            passadas++;

            System.out.println("\n=====================================================================");
            System.out.println(" SUCESSO TOTAL: Todas as " + passadas + "/" + totalSuites + " suites de testes passaram com 100% de sucesso!");
            System.out.println("=====================================================================");
        } catch (Throwable t) {
            System.err.println("\n=====================================================================");
            System.err.println(" FALHA NA SUITE DE TESTES: " + t.getMessage());
            t.printStackTrace();
            System.err.println("=====================================================================");
            System.exit(1);
        }
    }
}

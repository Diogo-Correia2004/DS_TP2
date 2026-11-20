package pt.ulisboa.bairrosolar.anomaly_detector;

import pt.ulisboa.bairrosolar.anomaly_detector.domain.AnomalyThresholdPolicy;
import pt.ulisboa.bairrosolar.anomaly_detector.messaging.EventPublisher;
import pt.ulisboa.bairrosolar.anomaly_detector.persistence.AnomalyDetectorRepository;

/**
 * Alias com a grafia convencional em inglês (Detector vs Dectector),
 * herdando integralmente o comportamento de ProductionAnomalyDectector.
 */
public class ProductionAnomalyDetector extends ProductionAnomalyDectector {

    public ProductionAnomalyDetector(
            AnomalyDetectorRepository repository,
            EventPublisher publisher,
            AnomalyThresholdPolicy policy
    ) {
        super(repository, publisher, policy);
    }
}

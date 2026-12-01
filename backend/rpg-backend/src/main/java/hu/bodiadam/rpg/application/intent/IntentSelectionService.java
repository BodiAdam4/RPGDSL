package hu.bodiadam.rpg.application.intent;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Service
public class IntentSelectionService {

    private static final Logger log = LoggerFactory.getLogger(IntentSelectionService.class);

    private final IntentClassifier classifier;
    private final double threshold;

    public IntentSelectionService(IntentClassifier classifier, @Value("${game.intent.confidence-threshold:0.75}") Double threshold) {
        if (classifier == null) throw new IllegalArgumentException("Classifier must not be null");
        if (threshold == null || !Double.isFinite(threshold) || threshold < 0.0 || threshold > 1.0) throw new IllegalArgumentException("Threshold must be finite and between 0 and 1");
        this.classifier = classifier;
        this.threshold = threshold;
    }

    public IntentSelectionResult select(IntentClassificationRequest request) {
        if (request == null) throw new IllegalArgumentException("Classification request must not be null");

        IntentClassification classification;
        try {
            classification = classifier.classify(request);
        } catch (IntentClassifierException exception) {
            log.warn("Intent classification failed: {} - {}", exception.failure(), exception.getMessage());
            if (exception.failure() == IntentClassifierFailure.INTERRUPTED) Thread.currentThread().interrupt();
            return failure(IntentSelectionResult.Status.PROVIDER_FAILURE, exception.failure());
        }

        if (classification == null) {
            return failure(IntentSelectionResult.Status.INVALID_RESPONSE, IntentClassifierFailure.INVALID_RESPONSE);
        }

        try {
            request.validateClassification(classification);
        } catch (IllegalArgumentException exception) {
            return failure(IntentSelectionResult.Status.INVALID_RESPONSE, IntentClassifierFailure.UNKNOWN_LABEL);
        }

        var confidence = Optional.of(classification.confidence());
        log.info("Intent classified: intent={} confidence={} threshold={}",
                classification.intentName(), classification.confidence(), threshold);

        if (IntentClassificationRequest.NO_MATCH_TOKEN.equals(classification.intentName())) {
            return new IntentSelectionResult(IntentSelectionResult.Status.NO_MATCH, Optional.empty(), confidence, Optional.empty());
        }

        if (classification.confidence() < threshold) {
            return new IntentSelectionResult(IntentSelectionResult.Status.NEEDS_CLARIFICATION, Optional.empty(), confidence, Optional.empty());
        }

        var selected = request.allowedIntents().stream()
                .filter(option -> option.name().equals(classification.intentName()))
                .findFirst()
                .orElseThrow();

        return new IntentSelectionResult(IntentSelectionResult.Status.MATCHED, Optional.of(selected), confidence, Optional.empty());
    }

    private static IntentSelectionResult failure(IntentSelectionResult.Status status, IntentClassifierFailure reason) {
        return new IntentSelectionResult(status, Optional.empty(), Optional.empty(), Optional.of(reason));
    }
}
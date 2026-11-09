package hu.bodiadam.rpg.application.intent;

public interface IntentClassifier {

    IntentClassification classify(IntentClassificationRequest request)
            throws IntentClassifierException;
}
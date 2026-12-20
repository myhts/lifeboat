package dev.lifeboat.investigator;

import java.nio.file.Path;
import java.util.Map;

/** Chooses live or recorded: recorded is the default, and also when there is no key. */
public final class ModelClients {

    private ModelClients() {
    }

    public static ModelClient create(String mode, String apiKey, boolean record,
                                     Map<String, AssistantTurn> recordedAnswers, Path recordFile,
                                     HttpTransport transport) {
        if ("live".equalsIgnoreCase(mode) && apiKey != null && !apiKey.isBlank()) {
            return new FireworksModelClient(apiKey, transport, record, recordFile);
        }
        return new RecordedModelClient(recordedAnswers);
    }
}

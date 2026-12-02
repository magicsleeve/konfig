package org.example.generated;

import io.github.magicsleeve.konfig.Konfig;
import io.github.magicsleeve.konfig.KonfigLoader;
import java.util.Map;

@Konfig.Configuration
public class BatchSpec {

    public KonfigLoader<?> batch() {
        return Konfig.builder()
                .templates("konfig/generated/batch.yaml", "konfig/generated/batch.json", "konfig/generated/batch.env")
                .build();
    }

    public KonfigLoader<Map<String, Object>> batchMap() {
        return Konfig.<Map<String, Object>>builder()
                .className("BatchMap")
                .templates("konfig/generated/batch.yaml", "konfig/generated/batch.json", "konfig/generated/batch.env")
                .build();
    }
}

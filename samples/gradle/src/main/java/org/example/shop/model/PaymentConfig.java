package org.example.shop.model;

import io.github.emuggie.konfig.Konfig;
import java.time.Duration;
import java.util.Map;
import org.example.shop.support.DurationDeserializer;

public record PaymentConfig(Payment payment) {

    public record Payment(
            String provider,
            int timeoutMillis,
            long settlementLimit,
            boolean sandbox,
            @Konfig.Json(deserializer = DurationDeserializer.class) Duration settlementCycle,
            Retry retry,
            String[] currencies,
            Map<String, Double> fees) {
    }

    public record Retry(int max, long backoffMillis) {
    }
}

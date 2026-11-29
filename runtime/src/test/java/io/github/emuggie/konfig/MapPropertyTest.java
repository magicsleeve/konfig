package io.github.emuggie.konfig;

import io.github.emuggie.konfig.schema.KonfigCompatibilityException;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MapPropertyTest {

    @Test
    void acceptsAnyEntryKeyOfADeclaredMap() throws Exception {
        KonfigLoader.Builder<PaymentConfig> builder = Konfig.builder(PaymentConfig.class);
        builder.template("templates/map/payment.json");
        builder.json.string("{\"payment\":{\"provider\":\"toss\",\"fees\":{\"card\":2.0,\"crypto\":3.5}}}");

        PaymentConfig config = builder.build().build();

        assertEquals(Map.of("card", 2.0, "crypto", 3.5), config.payment().fees());
    }

    @Test
    void laterSourcesReplaceWholeMaps() throws Exception {
        KonfigLoader.Builder<PaymentConfig> builder = Konfig.builder(PaymentConfig.class);
        builder.template("templates/map/payment.json");
        builder.json.string("{\"payment\":{\"provider\":\"toss\",\"fees\":{\"card\":1.5,\"bank\":0.8}}}");
        builder.json.string("{\"payment\":{\"fees\":{\"crypto\":3.5}}}");

        PaymentConfig config = builder.build().build();

        assertEquals("toss", config.payment().provider());
        assertEquals(Map.of("crypto", 3.5), config.payment().fees());
    }

    @Test
    void validatesMapEntriesAgainstTheDeclaredValueType() {
        KonfigLoader.Builder<PaymentConfig> builder = Konfig.builder(PaymentConfig.class);
        builder.template("templates/map/payment.json");
        builder.json.string("{\"payment\":{\"fees\":{\"crypto\":\"free\"}}}");

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> builder.build().build());

        assertTrue(exception.getMessage().contains("payment.fees.crypto"));
    }

    @Test
    void bindsMapsOfObjects() throws Exception {
        KonfigLoader.Builder<RegionConfig> builder = Konfig.builder(RegionConfig.class);
        builder.template("templates/map/regions.yaml");
        builder.yaml.string("""
                regions:
                  us:
                    endpoint: https://us.example.com
                    weight: 2
                  eu:
                    endpoint: https://eu.example.com
                    weight: 3
                """);

        RegionConfig config = builder.build().build();

        assertEquals(List.of("us", "eu"), List.copyOf(config.regions().keySet()));
        assertEquals(new Region("https://eu.example.com", 3), config.regions().get("eu"));
    }

    @Test
    void bindsAnnotatedMapsAndPropertiesEntries() throws Exception {
        Properties properties = new Properties();
        properties.setProperty("limits.daily", "10");
        properties.setProperty("limits.monthly", "300");
        KonfigLoader.Builder<AnnotatedMapConfig> builder = Konfig.builder(AnnotatedMapConfig.class);
        builder.templates("templates/map/payment.json", "templates/map/limits.properties");
        builder.json.string("{\"payment\":{\"fees\":{\"bank\":0.5}}}");
        builder.property.property(properties);

        AnnotatedMapConfig config = builder.build().build();

        assertEquals(Map.of("bank", 0.5), config.fees());
        assertEquals(Map.of("daily", 10, "monthly", 300), config.limits());
    }

    @Test
    void rejectsMapsWithoutStringKeys() {
        KonfigLoader.Builder<IntegerKeyConfig> builder = Konfig.builder(IntegerKeyConfig.class);
        builder.template("templates/map/regions.yaml");

        KonfigCompatibilityException exception = assertThrows(KonfigCompatibilityException.class,
                () -> builder.build().build());

        assertTrue(exception.getMessage().contains("must declare String keys"));
    }

    record PaymentConfig(Payment payment) {
    }

    record Payment(String provider, Map<String, Double> fees) {
    }

    record RegionConfig(Map<String, Region> regions) {
    }

    record Region(String endpoint, int weight) {
    }

    record AnnotatedMapConfig(
            @Konfig.Json(name = "payment.provider") String provider,
            @Konfig.Json(name = "payment.fees") Map<String, Double> fees,
            @Konfig.Properties(name = "limits") Map<String, Integer> limits) {
    }

    record IntegerKeyConfig(Map<Integer, Region> regions) {
    }
}

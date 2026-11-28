package org.example.shop;

import io.github.emuggie.konfig.Konfig;
import org.example.shop.model.PaymentConfig;
import org.example.shop.model.PlatformConfig;
import org.example.shop.model.ShopConfig;

@Konfig.Configuration(basePackage = "org.example.shop.generated")
public class ShopSpec {

    public Konfig.ValueObject<ShopConfig> shop() {
        return Konfig.ValueObject.builder(ShopConfig.class)
                .template("konfig/shop/shop.yaml")
                .build();
    }

    public Konfig.ValueObject<PaymentConfig> payment() {
        return Konfig.ValueObject.builder(PaymentConfig.class)
                .template("konfig/shop/payment.json")
                .build();
    }

    public Konfig.ValueObject<PlatformConfig> platform() {
        return Konfig.ValueObject.builder(PlatformConfig.class)
                .templates(
                        "konfig/shop/features.xml",
                        "konfig/shop/infra.toml",
                        "konfig/shop/secrets.env",
                        "konfig/shop/limits.properties")
                .build();
    }

    public Konfig.ValueObject<?> catalogConfig() {
        return Konfig.ValueObject.builder()
                .templates("konfig/shop/catalog.yaml", "konfig/shop/catalog.json")
                .build();
    }
}

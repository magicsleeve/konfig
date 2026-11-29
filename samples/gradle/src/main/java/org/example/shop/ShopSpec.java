package org.example.shop;

import io.github.emuggie.konfig.Konfig;
import io.github.emuggie.konfig.KonfigLoader;
import org.example.shop.model.PaymentConfig;
import org.example.shop.model.PlatformConfig;
import org.example.shop.model.ShopConfig;

@Konfig.Configuration(basePackage = "org.example.shop.generated")
public class ShopSpec {

    public KonfigLoader<ShopConfig> shop() {
        return Konfig.builder(ShopConfig.class)
                .template("konfig/shop/shop.yaml")
                .resource("defaults/shop/shop.yaml")
                .build();
    }

    public KonfigLoader<PaymentConfig> payment() {
        return Konfig.builder(PaymentConfig.class)
                .template("konfig/shop/payment.json")
                .resource("defaults/shop/payment.json")
                .build();
    }

    public KonfigLoader<PlatformConfig> platform() {
        return Konfig.builder(PlatformConfig.class)
                .templates(
                        "konfig/shop/features.xml",
                        "konfig/shop/infra.toml",
                        "konfig/shop/secrets.env",
                        "konfig/shop/limits.properties")
                .resource("defaults/shop/features.xml")
                .resource("defaults/shop/infra.toml")
                .resource("defaults/shop/limits.properties")
                .build();
    }

    public KonfigLoader<?> catalogConfig() {
        return Konfig.builder()
                .templates("konfig/shop/catalog.yaml", "konfig/shop/catalog.json")
                .resource("defaults/shop/catalog.yaml")
                .resource("defaults/shop/catalog.json")
                .build();
    }
}

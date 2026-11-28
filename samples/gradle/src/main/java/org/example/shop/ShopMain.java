package org.example.shop;

import java.util.Arrays;
import org.example.shop.generated.ShopSpec;
import org.example.shop.model.PaymentConfig;
import org.example.shop.model.PlatformConfig;
import org.example.shop.model.ShopConfig;

public class ShopMain {
    public static void main(String[] args) throws Exception {
        ShopConfig shop = ShopSpec.shop()
                .file("config/shop-override.yaml")
                .build();
        PaymentConfig payment = ShopSpec.payment()
                .resource("config/payment-override.json")
                .build();
        PlatformConfig platform = ShopSpec.platform()
                .env()
                .build();
        var catalog = ShopSpec.catalogConfig().build();

        System.out.println("shop: " + shop);
        System.out.println("payment: " + payment + " currencies=" + Arrays.toString(payment.payment().currencies()));
        System.out.println("platform: " + platform);
        System.out.println("catalog: " + catalog);
    }
}

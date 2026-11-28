package org.example.shop.model;

import java.util.List;

public record ShopConfig(Shop shop) {

    public record Shop(
            String name,
            boolean open,
            int maxOrders,
            long revenueTarget,
            String tagline,
            Owner owner,
            List<String> categories,
            List<Warehouse> warehouses) {
    }

    public record Owner(String name, Contact contact) {
    }

    public record Contact(String email, String phone) {
    }

    public record Warehouse(String code, int capacity, boolean active) {
    }
}

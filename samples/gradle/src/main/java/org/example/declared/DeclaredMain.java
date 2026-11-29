package org.example.declared;

public class DeclaredMain {

    public static void main(String[] args) throws Exception {
        AppConfig config = org.example.declared.konfig.AppSpec.app()
                .resource("defaults/declared/app.yaml")
                .resource("defaults/declared/app.toml")
                .resource("defaults/declared/app.json")
                .resource("defaults/declared/app.xml")
                .resource("defaults/declared/app.properties")
                .file("config/declared/production.yaml")
                .file("config/declared/production.toml")
                .file("config/declared/production.json")
                .env()
                .build();

        System.out.println("server      : " + config.server());
        System.out.println("worker      : " + config.worker());
        System.out.println("database    : " + config.database());
        System.out.println("features    : " + config.features());
        System.out.println("rate limit  : " + config.requestsPerSecond() + " req/s");
        System.out.println("maintenance : " + config.maintenanceDate());
    }
}

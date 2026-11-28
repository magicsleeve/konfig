package org.example.model;

import io.github.emuggie.konfig.Konfig;

public record ServerConfig(Server server, @Konfig.SystemEnv(name = "SERVER_PORT") int listenPort) {
    public record Server(String host, int port) {
    }
}

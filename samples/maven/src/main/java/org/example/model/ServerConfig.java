package org.example.model;

public record ServerConfig(Server server) {
    public record Server(String host, int port) {
    }
}

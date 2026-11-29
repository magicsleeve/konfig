package org.example.shop.model;
import io.github.emuggie.konfig.Konfig;

public class TestDTO {
  @Konfig.Json(deserializer = )
  private Data data;

  public Data getData() {
    return data;
  }

  public static class Data {
    @Konfig.Json
    private String id;

    public String getId() {
      return id;
    }
  }
}





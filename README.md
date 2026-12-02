English | [한국어](README.ko.md)

# Konfig

**Template-driven Java configuration with runtime source loading and build-time validation.**

Konfig reads configuration from YAML, JSON, TOML, XML, Properties, and environment variables, binds it to Java records or POJOs, and validates it against a typed template. Templates describe the keys, types, defaults, and required values; application sources provide the values.

## Requirements

- Java 21 or later

## Install

Add the runtime dependency on Maven Central:

```kotlin
dependencies {
    implementation("io.github.magicsleeve:konfig-runtime:0.0.1")
}
```

For Gradle, apply the Konfig plugin from the Gradle Plugin Portal:

```kotlin
plugins {
    id("io.github.magicsleeve.konfig") version "0.0.1"
}

dependencies {
    implementation("io.github.magicsleeve:konfig-runtime:0.0.1")
}
```

The Gradle plugin searches `src/main/java` for `@Konfig.Configuration` specs and also supports specs under `src/konfig/java`. It generates types and accessors before `compileJava`.

The Maven plugin is not published yet and is currently unpublished/experimental. The runtime is also available through Maven:

```xml
<dependency>
  <groupId>io.github.magicsleeve</groupId>
  <artifactId>konfig-runtime</artifactId>
  <version>0.0.1</version>
</dependency>
```

## Quick start

Define a configuration type and a spec in `src/main/java`:

```java
package com.example;

import io.github.magicsleeve.konfig.Konfig;
import io.github.magicsleeve.konfig.KonfigLoader;

@Konfig.Configuration
public class AppSpec {
    public KonfigLoader<AppConfig> app() {
        return Konfig.builder(AppConfig.class)
                .template("konfig/application.yaml")
                .build();
    }
}

record AppConfig(Server server) {
    record Server(String host, int port) {
    }
}
```

Describe the contract in `src/main/resources/konfig/application.yaml`:

```yaml
server:
  host: String(localhost)
  port: int(8080)
```

Load sources and build the object:

```java
import com.example.konfig.AppSpec;

AppConfig config = AppSpec.app()
        .resource("defaults/application.yaml")
        .file("config/application.yaml")
        .env()
        .build();

System.out.println(config.server().host());
System.out.println(config.server().port());
```

The generated accessor is in a `konfig` subpackage: `com.example.konfig.AppSpec`. It returns a typed `KonfigLoader<AppConfig>`.

With the Gradle plugin, this complete flow is checked during build. Without the plugin, `Konfig.builder(AppConfig.class)` loads and validates the template at runtime.

## Configuration sources

Sources are applied in the order they are added. Later sources override earlier sources; lists and maps are replaced as a whole.

```java
AppConfig config = AppSpec.app()
        .resource("defaults/application.yaml")
        .file("config/application.yaml")
        .properties(System.getProperties())
        .json("{\"server\":{\"port\":9090}}")
        .env("APP")
        .build();
```

| Source | Methods |
| --- | --- |
| Classpath resource | `resource("defaults/application.yaml")` |
| File | `file("config/application.yaml")`, `file(Path)` |
| YAML string | `yaml(text)` |
| JSON string | `json(text)` |
| TOML string | `toml(text)` |
| XML string | `xml(text)` |
| Properties | `properties(properties)` |
| Environment variables | `env()`, `env("APP")` |
| Cancel environment values | `clearEnv()` |

Files and resources select YAML, JSON, TOML, XML, or Properties format from their extension. `env("APP")` reads names with an `APP_` prefix. `clearEnv()` removes environment values applied by earlier source calls while keeping other sources.

Environment-variable templates use `KEY=TYPE`:

```env
DB_PASSWORD=String
SERVER_PORT=int
```

Environment templates do not perform variable substitution. The environment variable name declared in the template is the name without a runtime prefix.

## Template types

Every value in a template is a Java type declaration. Literal numbers, booleans, and ordinary strings are not treated as type declarations.

| Notation | Meaning |
| --- | --- |
| `int` | Required value |
| `int(8080)` | Default value; sources added later override it |
| `String?` | Optional value; `null` when absent |
| `String()` | Default empty string |
| `["T"]` | List of `T` |
| `[{ "name": "String" }]` | List of objects |
| `Map<String, T>` | Map with string keys and `T` values |
| `$key` | Dynamic key for an object map |

For example:

```yaml
host: String(localhost)
port: int(8080)
region: String?
features: ["String"]
limits: Map<String, Integer>
routes:
  $key:
    path: String
    timeout: long
```

Supported scalar types include `int`, `Integer`, `long`, `Long`, `double`, `Double`, `boolean`, `Boolean`, `String`, `BigInteger`, `BigDecimal`, `LocalDate`, `LocalDateTime`, `LocalTime`, and `Instant`.

Defaults must be valid values of the declared type; dates and times use ISO formats. Primitive types cannot be nullable: use `Integer?`, not `int?`. Lists and objects cannot have inline defaults; add a list or map default as a first resource or file source instead.

A list element can itself be nullable, for example `["String?"]`. Missing required values are reported together by `build()` as `IllegalStateException`. Range and format validation belongs in the Java type.

## Locators and field keys

Locators find a Java property path in a format's template and sources. Konfig provides:

- `ExactLocator` — exact key names
- `KebabCaseLocator` — Java `maxConnections` to `max-connections`
- `UpperSnakeCaseLocator` — Java `serverHost` to `SERVER_HOST`
- `NamingLocator` — custom name transformation

Configure a locator on the format group:

```java
KonfigLoader.Builder<AppConfig> builder = Konfig.builder(AppConfig.class);
builder.yaml.setLocator(KebabCaseLocator.INSTANCE);
builder.toml.setLocator(KebabCaseLocator.INSTANCE);
builder.template("konfig/application.yaml");
```

You can bind a field to an exact key or format:

```java
record AppConfig(
        @Konfig.Yaml(name = "legacy.port") int legacyPort,
        @Konfig.Json(name = "listen.port") int jsonPort,
        @Konfig.Properties(name = "limits.requests-per-second") int requestsPerSecond,
        @Konfig.SystemEnv(name = "DB_PASSWORD") String password) {
}
```

`relative = false` makes an annotation path relative to the template root instead of the containing object. One template key can be owned by only one field.

## Mixin and custom deserializers

A field can deserialize a complete object subtree and mix in separately annotated fields from other keys:

```java
record AppConfig(
        @Konfig.Json(deserializer = DatabaseUrlDeserializer.class)
        Database database) {
}

record Database(
        String host,
        int port,
        @Konfig.SystemEnv(name = "DB_PASSWORD") String password) {
}
```

The deserializer receives the format's native value. Annotated properties outside the deserialized subtree may fill additional fields on that object. An annotation inside the deserialized subtree is a conflict and is rejected.

Format-specific deserializer interfaces are available for JSON, YAML, TOML, XML, Properties, and environment variables. Source group deserializers can be configured with `builder.json.setDeserializer(...)`; annotation deserializers take precedence.

## Validation

Konfig performs compatibility checks for templates and target types:

- Every template value key must be owned by exactly one field.
- Every field must match an allowed template key unless it is `transient`.
- Field types must match declared template types. Primitive and wrapper types are distinguished by the template.
- Collection element types and map value types must be concrete.
- Map keys must be strings.
- A source must not contain a key outside the template contract.
- Lists and maps replace earlier values instead of merging entries.

For Jakarta Bean Validation, add constraints to the Java type and mark nested objects with `@Valid`:

```java
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

record AppConfig(@Valid Server server) {
    record Server(@NotBlank String host, int port) {
    }
}
```

Constraint violations throw `ConstraintViolationException`. Missing required values throw `IllegalStateException`. The Gradle and Maven plugins run the same compatibility checks during generation/build; runtime loading also checks the contract when plugin-generated verification is not used.

## Generated types

When `KonfigLoader<?>` has no concrete target type, the plugin generates records grouped by format:

```java
public KonfigLoader<?> batch() {
    return Konfig.builder()
            .templates("konfig/batch.yaml", "konfig/batch.json", "konfig/batch.env")
            .build();
}
```

Access generated fields by format and original key structure:

```java
Batch batch = BatchSpec.batch()
        .resource("defaults/batch.json")
        .file("config/production.yaml")
        .env()
        .build();

batch.yaml().job().parallelism();
batch.json().storage().bucket();
batch.env().batchApiToken();
```

Kebab-case and other key names become Java component names. Key collisions after conversion are build errors. A `KonfigLoader<Map<String, Object>>` return type produces the same structure as a key-preserving map, with keys left in their original form.

## Publishing

| Artifact | Repository |
| --- | --- |
| `io.github.magicsleeve:konfig-runtime:0.0.1` | Maven Central |
| `io.github.magicsleeve.konfig` / `0.0.1` | Gradle Plugin Portal |

The Maven plugin is unpublished/experimental. Release details are in [docs/DESIGN.md](docs/DESIGN.md).

## License

[MIT](LICENSE)

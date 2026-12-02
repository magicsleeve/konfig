[English](README.md) | 한국어

# Konfig

**템플릿을 기준으로 빌드 시 검증하고 런타임에 설정 소스를 읽는 Java 설정 라이브러리입니다.**

Konfig는 YAML, JSON, TOML, XML, Properties, 환경 변수에서 설정을 읽어 Java record 또는 POJO에 바인딩하고, 타입 템플릿에 맞게 검증합니다. 템플릿은 키, 타입, 기본값, 필수 값을 선언하고 애플리케이션 소스가 실제 값을 제공합니다.

## 요구 사항

- Java 21 이상

## 설치

Maven Central의 runtime 의존성을 추가합니다.

```kotlin
dependencies {
    implementation("io.github.magicsleeve:konfig-runtime:0.0.1")
}
```

Gradle에서는 Gradle Plugin Portal의 Konfig 플러그인을 적용합니다.

```kotlin
plugins {
    id("io.github.magicsleeve.konfig") version "0.0.1"
}

dependencies {
    implementation("io.github.magicsleeve:konfig-runtime:0.0.1")
}
```

Gradle 플러그인은 `src/main/java`의 `@Konfig.Configuration` Spec을 찾고 `src/konfig/java`도 지원합니다. `compileJava` 전에 타입과 접근자를 생성합니다.

Maven 플러그인은 아직 배포하지 않았으며, 현재는 미배포/실험 단계입니다. runtime은 Maven에서도 사용할 수 있습니다.

```xml
<dependency>
  <groupId>io.github.magicsleeve</groupId>
  <artifactId>konfig-runtime</artifactId>
  <version>0.0.1</version>
</dependency>
```

## 빠른 시작

`src/main/java`에 설정 타입과 Spec을 정의합니다.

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

`src/main/resources/konfig/application.yaml`에 계약을 작성합니다.

```yaml
server:
  host: String(localhost)
  port: int(8080)
```

소스를 추가하고 객체를 만듭니다.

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

생성 접근자는 `konfig` 하위 패키지에 들어갑니다. 위 예제에서는 `com.example.konfig.AppSpec`이며 타입이 지정된 `KonfigLoader<AppConfig>`를 반환합니다.

Gradle 플러그인을 사용하면 전체 흐름이 빌드 중 검증됩니다. 플러그인이 없으면 `Konfig.builder(AppConfig.class)`가 템플릿을 런타임에 로드하고 검증합니다.

## 설정 소스

소스는 추가한 순서대로 적용됩니다. 뒤에 추가한 소스가 앞 소스를 덮어쓰며, 리스트와 Map은 항목별로 합치지 않고 통째로 교체됩니다.

```java
AppConfig config = AppSpec.app()
        .resource("defaults/application.yaml")
        .file("config/application.yaml")
        .properties(System.getProperties())
        .json("{\"server\":{\"port\":9090}}")
        .env("APP")
        .build();
```

| 소스 | 메서드 |
| --- | --- |
| 클래스패스 리소스 | `resource("defaults/application.yaml")` |
| 파일 | `file("config/application.yaml")`, `file(Path)` |
| YAML 문자열 | `yaml(text)` |
| JSON 문자열 | `json(text)` |
| TOML 문자열 | `toml(text)` |
| XML 문자열 | `xml(text)` |
| Properties | `properties(properties)` |
| 환경 변수 | `env()`, `env("APP")` |
| 환경 변수 값 취소 | `clearEnv()` |

파일과 리소스는 확장자로 YAML, JSON, TOML, XML, Properties 포맷을 선택합니다. `env("APP")`은 `APP_` 접두사가 붙은 이름을 읽습니다. `clearEnv()`는 앞선 환경 변수 호출로 적용된 값을 취소하고 다른 소스는 유지합니다.

환경 변수 템플릿은 `KEY=TYPE` 형식입니다.

```env
DB_PASSWORD=String
SERVER_PORT=int
```

환경 변수 템플릿은 변수 치환을 하지 않습니다. 템플릿에 선언한 이름은 런타임 접두사가 없는 원래 이름입니다.

## 템플릿 타입

템플릿의 모든 값은 Java 타입 선언입니다. 숫자, 불리언, 일반 문자열은 타입 선언이 아닙니다.

| 표기 | 의미 |
| --- | --- |
| `int` | 필수 값 |
| `int(8080)` | 기본값이며 뒤에 추가한 소스가 덮어씀 |
| `String?` | 선택 값이며 없으면 `null` |
| `String()` | 기본값이 빈 문자열 |
| `["T"]` | `T` 원소 리스트 |
| `[{ "name": "String" }]` | 객체 리스트 |
| `Map<String, T>` | 문자열 키와 `T` 값을 가진 Map |
| `$key` | 객체 Map의 동적 키 |

예시는 다음과 같습니다.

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

지원하는 스칼라 타입은 `int`, `Integer`, `long`, `Long`, `double`, `Double`, `boolean`, `Boolean`, `String`, `BigInteger`, `BigDecimal`, `LocalDate`, `LocalDateTime`, `LocalTime`, `Instant`입니다.

기본값은 선언한 타입으로 해석할 수 있어야 하며 날짜와 시간은 ISO 형식을 사용합니다. 기본형은 null을 허용하지 않으므로 `int?` 대신 `Integer?`를 사용합니다. 리스트와 객체는 템플릿에 기본값을 인라인으로 둘 수 없으며, 리소스나 파일의 첫 소스로 기본값을 제공합니다.

리스트 원소 자체는 `["String?"]`처럼 null을 허용할 수 있습니다. 필수 값이 빠지면 `build()`가 모든 누락 항목을 모아 `IllegalStateException`으로 알립니다. 범위와 형식 검사는 Java 타입에 속합니다.

## Locator와 필드 키

Locator는 Java 속성 경로를 각 포맷 템플릿과 source에서 찾습니다.

- `ExactLocator` — 키 이름 그대로
- `KebabCaseLocator` — Java의 `maxConnections`를 `max-connections`로 변환
- `UpperSnakeCaseLocator` — Java의 `serverHost`를 `SERVER_HOST`로 변환
- `NamingLocator` — 사용자 지정 이름 변환

포맷별 설정으로 Locator를 지정합니다.

```java
KonfigLoader.Builder<AppConfig> builder = Konfig.builder(AppConfig.class);
builder.yaml.setLocator(KebabCaseLocator.INSTANCE);
builder.toml.setLocator(KebabCaseLocator.INSTANCE);
builder.template("konfig/application.yaml");
```

필드에 정확한 키나 포맷을 지정할 수도 있습니다.

```java
record AppConfig(
        @Konfig.Yaml(name = "legacy.port") int legacyPort,
        @Konfig.Json(name = "listen.port") int jsonPort,
        @Konfig.Properties(name = "limits.requests-per-second") int requestsPerSecond,
        @Konfig.SystemEnv(name = "DB_PASSWORD") String password) {
}
```

`relative = false`는 어노테이션 경로를 담는 객체가 아니라 템플릿 루트 기준으로 해석합니다. 템플릿 키는 하나의 필드만 점유할 수 있습니다.

## mixin과 사용자 deserializer

필드가 객체 서브트리를 직접 deserializer로 변환하고, 다른 키의 어노테이션 필드를 덧붙일 수 있습니다.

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

deserializer는 해당 포맷의 원본 값을 받습니다. deserializer가 점유한 서브트리 밖의 어노테이션 속성은 같은 객체에 추가로 바인딩할 수 있습니다. deserializer가 점유한 서브트리 안을 가리키는 어노테이션은 충돌로 처리됩니다.

JSON, YAML, TOML, XML, Properties, 환경 변수에는 포맷별 deserializer 인터페이스가 있습니다. `builder.json.setDeserializer(...)`로 소스 그룹 기본 deserializer를 설정할 수 있으며 어노테이션 deserializer가 우선합니다.

## 검증

Konfig는 템플릿과 대상 타입의 호환성을 검사합니다.

- 템플릿의 모든 값 키는 정확히 하나의 필드만 점유해야 합니다.
- `transient`가 아닌 모든 필드는 허용된 템플릿 키와 대응해야 합니다.
- 필드 타입은 템플릿 선언 타입과 일치해야 합니다. 템플릿의 기본형과 래퍼는 구분해서 표기합니다.
- 컬렉션 원소 타입과 Map 값 타입은 구체적이어야 합니다.
- Map 키는 문자열이어야 합니다.
- source는 템플릿 계약에 없는 키를 포함할 수 없습니다.
- 리스트와 Map은 앞선 값을 항목별로 합치지 않고 통째로 교체합니다.

Jakarta Bean Validation은 제약 어노테이션을 Java 타입에 추가하고 중첩 객체에는 `@Valid`를 표시합니다.

```java
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

record AppConfig(@Valid Server server) {
    record Server(@NotBlank String host, int port) {
    }
}
```

제약 위반은 `ConstraintViolationException`으로, 필수 값 누락은 `IllegalStateException`으로 알립니다. Gradle과 Maven 플러그인은 생성·빌드 단계에서 같은 호환성 검사를 수행하며, 플러그인으로 생성하지 않은 경우 런타임 로드에서도 계약을 검사합니다.

## 생성 타입

`KonfigLoader<?>`에 구체적인 대상 타입이 없으면 플러그인이 포맷별 record를 생성합니다.

```java
public KonfigLoader<?> batch() {
    return Konfig.builder()
            .templates("konfig/batch.yaml", "konfig/batch.json", "konfig/batch.env")
            .build();
}
```

생성 필드는 포맷과 원래 키 구조로 접근합니다.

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

kebab-case 등은 Java 식별자로 변환됩니다. 변환 후 이름이 충돌하면 빌드 오류가 발생합니다. `KonfigLoader<Map<String, Object>>`를 반환하면 키를 원래 형태로 유지한 같은 구조를 Map으로 받을 수 있습니다.

## 배포

| 산출물 | 저장소 |
| --- | --- |
| `io.github.magicsleeve:konfig-runtime:0.0.1` | Maven Central |
| `io.github.magicsleeve.konfig` / `0.0.1` | Gradle Plugin Portal |

Maven 플러그인은 미배포/실험 단계입니다. 배포 정보는 [docs/DESIGN.md](docs/DESIGN.md)에 있습니다.

## 라이선스

[MIT](LICENSE)

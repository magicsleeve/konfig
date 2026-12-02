# Konfig

Konfig는 Properties, 환경 변수, JSON, YAML, TOML, XML 설정 소스에서 Java 설정 객체를 생성하는 라이브러리입니다. `@Konfig.Configuration` Spec과 템플릿으로 record를 생성하고, 여러 런타임 소스를 추가하면 뒤에 추가한 소스의 값이 앞선 값을 덮어씁니다.

## 요구 사항

- Java 21 이상

## 프로젝트 구성

Konfig는 설정 템플릿을 기준으로 Java 설정 타입을 만들고, 런타임에 여러 설정 소스를 해당 타입에 바인딩합니다. 저장소는 다음 세 모듈로 구성됩니다.

| 모듈 | 역할 |
| --- | --- |
| `runtime` | `Konfig` API, 설정 소스 로더, Jakarta Bean Validation, 코드 생성기를 제공하는 런타임 라이브러리 |
| `plugins/gradle` | `src/konfig/java` Spec과 main source tree에서 자동 탐지한 Spec을 선행 컴파일하는 Gradle 플러그인 |
| `plugins/maven` | Maven에서 Spec을 먼저 컴파일하고 main 컴파일 전에 설정 타입을 생성하는 확장 플러그인 |

빌드 흐름은 Spec과 템플릿을 먼저 읽어 설정 record 및 Spec 패키지 아래 `konfig` 접근자 클래스를 생성하고, 애플리케이션 컴파일 시 생성 타입을 사용하게 하는 방식입니다. 런타임에는 접근자가 Spec을 등록하고, `build()`가 호출될 때 설정 소스를 순서대로 읽어 객체를 생성하고 검증합니다. 등록 정보는 재사용하지만 설정 객체의 로드 결과는 캐싱하지 않습니다.

## 저장소에서 빌드

저장소를 체크아웃하고 JDK 21 이상을 사용해 다음 명령을 실행합니다.

```shell
./gradlew build
```

모듈별 산출물은 `runtime/build/libs`, `plugins/gradle/build/libs`, `plugins/maven/build/libs`에 생성됩니다. 샘플 프로젝트는 `samples/gradle`, `samples/maven`, `samples/gradle-without-plugin`에 있습니다. 현재 버전은 `0.0.1`입니다.

샘플은 사용 방식별로 나뉩니다. 플러그인을 쓰는 `samples/gradle`·`samples/maven`에는 타입 지정과 자동 생성(Map 반환 포함) 케이스가, `samples/gradle-without-plugin`에는 플러그인 없이 타입을 지정해 읽는 케이스가 있습니다. 케이스별 설정 항목과 실행 방법은 [samples/README.md](samples/README.md)에 정리했습니다.

저장소 루트에서 `./gradlew publishToMavenLocal`을 실행한 뒤 샘플을 실행할 수 있습니다.

```shell
./gradlew publishToMavenLocal
./gradlew -p samples/gradle run
./gradlew -p samples/gradle runGenerated
./gradlew -p samples/gradle-without-plugin run
(cd samples/maven && DB_PASSWORD=from-environment mvn compile exec:java)
```

## 설치

runtime은 Maven Central(`io.github.magicsleeve:konfig-runtime`), Gradle 플러그인은 Gradle Plugin Portal(`io.github.magicsleeve.konfig`)에 배포합니다. Maven 플러그인은 아직 배포하지 않으므로 로컬에 게시해서 사용합니다. `runtime` 모듈(`io.github.magicsleeve:konfig-runtime`)이 런타임 API와 코드 생성기를 제공합니다. Gradle은 `src/konfig/java`와 main source tree에서 Spec을 찾아 선행 컴파일합니다. Maven 플러그인의 기본 Spec 경로는 `src/konfig/java`이며, `specSourceDirectory`와 `specResourceDirectory`로 바꿀 수 있습니다.

### Gradle

`plugins/gradle` 모듈의 `io.github.magicsleeve.konfig` 플러그인을 적용합니다. Gradle 플러그인은 `src/main/java`에서 `@Konfig.Configuration`이 붙은 Spec을 자동으로 찾아 먼저 컴파일하므로, main 클래스와 Spec을 같은 소스 디렉터리에 둘 수 있습니다. 기존처럼 `src/konfig/java`에 Spec을 분리해 두는 구성도 지원합니다.

플러그인은 `compileKonfigJava` → `generateKonfigSources` → `compileJava` 순서로 동작합니다. `generateKonfigSources`가 컴파일된 Spec을 실행해 템플릿을 검증하고, record와 접근자를 `build/generated/sources/konfig/java/main`에 생성합니다. 템플릿이나 Spec이 바뀌지 않으면 이 태스크는 건너뜁니다. annotation processor는 사용하지 않습니다.

```kotlin
plugins {
    id("io.github.magicsleeve.konfig") version "0.0.1"
}

dependencies {
    implementation("io.github.magicsleeve:konfig-runtime:0.0.1")
}
```

### Maven

`plugins/maven` 모듈의 `konfig-maven-plugin`을 `<extensions>true</extensions>`로 선언합니다. 실행 바인딩은 플러그인이 자동으로 추가합니다.

```xml
<dependencies>
  <dependency>
    <groupId>io.github.magicsleeve</groupId>
    <artifactId>konfig-runtime</artifactId>
    <version><!-- version --></version>
  </dependency>
</dependencies>

<build>
  <plugins>
    <plugin>
      <groupId>io.github.magicsleeve</groupId>
      <artifactId>konfig-maven-plugin</artifactId>
      <version><!-- version --></version>
      <extensions>true</extensions>
    </plugin>
  </plugins>
</build>
```

- `konfig:prepare`가 `process-resources` 단계에서 기본 경로 `src/konfig/java`를 `target/konfig-classes`로 컴파일하고 `src/konfig/resources`를 복사한 뒤, 결과를 `target/classes`에도 복사합니다. `specSourceDirectory`와 `specResourceDirectory`를 지정해 경로를 변경할 수 있습니다. 그래서 main 코드가 Spec 타입을 참조할 수 있고 JAR에도 포함됩니다.
- 이어서 컴파일된 Spec으로 템플릿을 검증하고 record와 접근자를 `target/generated-sources/konfig`에 생성한 뒤 compile source root에 추가합니다. 내용이 바뀐 파일만 다시 쓰고, 더 이상 생성되지 않는 파일은 지웁니다. 컴파일러 설정은 바꾸지 않으므로 다른 annotation processor 구성에 영향을 주지 않습니다.
- Spec이나 템플릿이 바뀌지 않으면 Spec 컴파일을 건너뜁니다.
- Maven이 JDK에서 실행되어야 합니다. Spec은 `maven.compiler.release`(없으면 `maven.compiler.source`/`target`)와 `project.build.sourceEncoding`으로 컴파일합니다.

## 빠른 시작

기본 구성에서는 Spec을 `src/konfig/java`에, 템플릿을 `src/konfig/resources`에 둡니다. 플러그인은 Spec을 먼저 컴파일한 다음 템플릿에서 record를 생성합니다. 샘플처럼 main 디렉터리를 사용하려면 `specSourceDirectory`와 `specResourceDirectory`를 지정합니다.

```java
package com.example;

import io.github.magicsleeve.konfig.Konfig;

@Konfig.Configuration
public class AppSpec {
    public KonfigLoader<?> appConfig() {
        KonfigLoader.Builder<?> builder = Konfig.builder();
        builder.template("application.yaml");
        return builder.build();
    }
}
```

템플릿에는 값이 아니라 타입을 적습니다.

```yaml
# src/konfig/resources/application.yaml
service-name: String
description: String?
server:
  host: String(0.0.0.0)
  port: int(8080)
  tags:
    - String
  limits: Map<String, Integer>
  routes:
    $key:
      path: String
      timeout: long
```

`src/konfig/resources/application.yaml`의 키와 타입으로 `com.example.konfig.AppConfig` record가 생성됩니다. 템플릿 경로는 classpath 루트 기준이며, 빌드 시에는 `src/konfig/resources`에서, 런타임에는 JAR 안의 리소스에서 같은 경로로 읽습니다. 함께 `com.example.konfig.AppSpec` 접근자가 생성되며, 런타임에는 이 접근자로 설정에 접근합니다. 실제 입력 source는 접근자 반환값에 지정합니다.

```java
AppConfig config = AppSpec.appConfig()
        .file("config/application.yaml")
        .file("config/application.properties")
        .env()
        .build();
```

템플릿은 `.yaml`, `.yml`, `.json`, `.toml`, `.properties`, `.xml`, `.env` 파일을 지원합니다. 런타임 파일과 리소스는 YAML, JSON, TOML, XML, Properties 포맷을 지원하며 `.file(...)`과 `.resource(...)`가 확장자로 포맷을 선택합니다. 문자열은 로더의 `json(...)`, `yaml(...)`, `toml(...)`, `xml(...)`로 전달할 수 있습니다. `.env` 템플릿은 `KEY=타입` 형식입니다(예: `SERVER_PORT=int`). `env("APP")`처럼 접두사를 지정해도 템플릿 이름에서 접두사를 제거하지 않으며, 변수 치환은 수행하지 않습니다.

플러그인이 처리하는 Spec의 각 설정 메서드는 `builder.template(path)`로 템플릿을 하나 이상 등록해야 합니다. 템플릿이 없는 설정은 빌드 오류입니다.

플러그인 없이도 `Konfig.builder(타입)`으로 직접 정의한 타입을 쓸 수 있습니다. 이때 템플릿 검증은 로더를 등록하거나 처음 로드할 때 수행합니다. 템플릿에서 타입을 생성하거나 빌드 시점에 검증하려면 플러그인이 필요합니다.

```java
package com.example;

import com.example.konfig.AppSpec;
import io.github.magicsleeve.konfig.Konfig;

public class Application {
    public static void main(String[] args) throws Exception {
        AppConfig config = AppSpec.appConfig()
                .resource("defaults/application.yaml")
                .file("config/override.yaml")
                .env()
                .build();
        System.out.println(config.yaml().server().host());
    }
}
```

소스는 추가한 순서대로 적용되고 뒤 소스가 앞 값을 덮어씁니다. 해당 필드의 값이 후속 소스에 없으면 앞선 소스의 값이 유지됩니다.

생성 record는 포맷별로 묶입니다. 위 템플릿이라면 `config.yaml().server().host()`, 환경 변수 템플릿이 있으면 `config.env().serverPort()`처럼 접근합니다. 키를 다른 포맷 템플릿으로 옮기면 접근 경로도 바뀌는데, 포맷도 계약의 일부이기 때문입니다. 같은 포맷 안에서 키를 Java 식별자로 바꾼 결과가 겹치면(`service-name`과 `serviceName`) 빌드 오류입니다. `Map<String, Object>`를 반환하는 Spec은 같은 구조를 키 변환 없이 담습니다(`{yaml={server={host=...}}, env={...}}`).

## 생성 접근자와 레지스트리

생성 record와 접근자는 기본적으로 Spec의 하위 `konfig` 패키지에 만들어집니다. 다른 패키지에 만들려면 `@Konfig.Configuration(basePackage = "com.example.model")`처럼 지정합니다. 메서드에 붙인 `basePackage`는 그 메서드의 생성 record에만 적용되고 클래스에 붙인 값보다 우선합니다. 접근자는 Spec 클래스마다 하나이므로 클래스에 붙인 `basePackage`를 따릅니다.

플러그인은 이 패키지에 Spec과 같은 이름의 접근자 클래스를 생성합니다. 예를 들어 `com.example.AppSpec`에는 `com.example.konfig.AppSpec`이 생성됩니다. 중첩 Spec은 바깥 클래스 이름을 이어 붙입니다(`Outer.InnerSpec` → `OuterInnerSpec`). 접근자 메서드는 Spec 메서드와 같은 이름의 정적 메서드이며, 타깃 타입이 지정된 `KonfigLoader<T>`를 반환합니다.

```java
package com.example.konfig;

public final class AppSpec {
    private static final com.example.AppSpec SPEC = new com.example.AppSpec();

    public static io.github.magicsleeve.konfig.KonfigLoader<com.example.konfig.AppConfig> appConfig()
            throws java.io.IOException, java.lang.ReflectiveOperationException {
        return io.github.magicsleeve.konfig.Konfig.getLoader(
                com.example.AppSpec.class, "appConfig", com.example.konfig.AppConfig.class,
                SPEC.appConfig(), true);
    }
}
```

- 런타임 코드는 Spec을 문자열이나 패키지 스캔이 아니라 클래스 참조로 가리키므로, Spec이나 메서드가 없으면 컴파일 오류가 납니다. 의존 라이브러리의 접근자도 라이브러리 JAR에 함께 포함됩니다.
- 생성 접근자는 Spec 인스턴스를 정적 필드에 한 번 저장하고, Spec 메서드를 직접 호출합니다. 따라서 IDE에서 생성 접근자와 Spec 메서드 사이의 사용 위치를 찾을 수 있고, 메서드 시그니처가 바뀌면 컴파일 오류로 드러납니다. 정적 Spec 메서드는 인스턴스 필드 없이 직접 호출합니다.
- 접근자가 전달한 설정 정의는 레지스트리에 등록됩니다. 등록 시 타깃 클래스 존재 여부와 템플릿 호환성(사용자가 클래스를 지정한 경우)을 검사하고, 이후에는 최초 등록된 설정 정의를 재사용합니다.
- 기동 시 일괄 검증이 필요하면 `Konfig.register(AppSpec.class, ...)`를 호출합니다. 플러그인 없이 사용할 때도 `Konfig.register`와 `Konfig.getLoader`를 직접 호출하면 됩니다.
- `@Konfig.Configuration`이 없는 클래스는 등록할 수 없습니다.
- 레지스트리는 설정 정의만 재사용합니다. `build()`는 호출할 때마다 소스에서 값을 다시 읽으며, 로드 결과는 캐싱하지 않습니다.

접근자가 반환하는 `KonfigLoader`는 불변입니다. `.file(...)`, `.resource(...)`, `.env()` 등 source 메서드는 소스를 추가한 복사본을 반환하고, `.build()`는 값을 적용한 뒤 Jakarta Bean Validation을 실행해 설정 객체를 반환합니다.

템플릿은 앱 설정의 계약입니다. 앱이 읽는 모든 키는 필수 여부와 관계없이 템플릿에 선언되어야 하며, 환경 변수만 읽는 설정도 `.env` 템플릿을 지정해야 합니다. 템플릿은 키별 타입과 선언된 입력 포맷도 정합니다. JSON 템플릿에 선언된 키의 값은 JSON source에서 와야 하며, 같은 키의 YAML 값은 타입과 내용이 맞더라도 `.build()`에서 거부됩니다. source에 템플릿에 없는 키가 있거나 값을 선언한 타입으로 해석할 수 없으면 예외가 발생합니다.

### 템플릿 타입 표기

- 값 자리에는 Java 타입 이름만 적습니다(대소문자 구분): `int`, `Integer`, `long`, `Long`, `double`, `Double`, `boolean`, `Boolean`, `String`, `BigInteger`, `BigDecimal`, `LocalDate`, `LocalDateTime`, `LocalTime`, `Instant`
- 숫자, 불리언, 일반 문자열 같은 리터럴 값과 `null`은 오류입니다.
- 컬렉션은 원소 타입 하나를 적습니다: `["Integer"]`, `[{ "name": "String" }]`
- Map은 값이 스칼라면 `"Map<String, Double>"`, 값이 객체면 `$key` 아래에 값 구조를 적습니다. XML의 객체 값 Map 표기는 아직 없습니다.
- 사용자 타입의 필드 타입은 템플릿 타입과 정확히 같아야 합니다(`int`와 `Integer`는 다릅니다). 컬렉션 원소와 Map 값은 기본형과 래퍼를 같은 것으로 봅니다. enum 필드는 `String`으로 선언합니다.
- 필수·선택·기본값은 타입 뒤에 표기합니다.

  | 표기 | 의미 |
  | --- | --- |
  | `int` | 필수(기본). 모든 source를 적용한 뒤 값이 없으면 `build()`에서 오류 |
  | `int(8080)` | 기본값. 템플릿 기본값이 가장 먼저 적용되고 source가 덮어씁니다 |
  | `Integer?` | 선택. 값이 없으면 `null` |
  | `String()` | 기본값이 빈 문자열 |

- 기본값은 첫 `(`부터 마지막 `)`까지이며 선언 타입으로 해석할 수 있어야 합니다(날짜·시간은 ISO 형식). `int?`(기본형은 null 불가), `String(x)?`(기본값과 선택 동시 지정), Map·리스트·객체의 기본값은 템플릿 오류입니다. 리스트·객체 기본값은 별도 파일을 `resource(...)`로 먼저 추가합니다.
- 리스트 원소 `["String?"]`는 원소의 null 허용입니다. 리스트·객체 자체는 필수이며, 객체 원소 안의 필수 필드도 검사합니다.
- 필수 검사는 값이 있어야 하므로 런타임 `build()`에서 하고, 빠진 키를 모두 모아 `IllegalStateException`으로 알립니다. 범위 같은 세부 검증은 Jakarta Bean Validation 어노테이션으로 합니다.

### 키 점유 규칙

- 같은 값 키는 전체 템플릿 중 한 곳에만 선언합니다. 같은 포맷 안이든 다른 포맷이든 겹치면 오류입니다. 객체 키는 하위 키가 겹치지 않으면 여러 템플릿(다른 포맷 포함)에 나눠 선언할 수 있습니다.
- 한 템플릿 키에는 필드 하나만 묶을 수 있습니다(1 key → 1 field).
- 템플릿의 모든 값 키는 어떤 필드에 묶여야 하고, 모든 필드는 템플릿 키를 가져야 합니다. 설정 값이 아닌 상태 관리용 필드는 `transient`로 표시하면 값 할당과 검증에서 빠집니다(POJO만 해당).
- deserializer를 지정한 객체 필드는 그 키 아래 전체를 점유합니다. 그 객체의 하위 필드에 붙인 어노테이션이 점유된 영역 밖(다른 키나 포맷)을 가리키면 deserializer 결과에 그 값을 덧씌웁니다(mixin). 점유된 영역 안을 가리키면 오류입니다.

### 필드 키 어노테이션

사용자 타입의 필드에 값을 받을 포맷과 키를 직접 지정할 수 있습니다.

```java
record AppConfig(
        Server server,
        @Konfig.Yaml(name = "legacy.port") int legacyPort,
        @Konfig.SystemEnv(name = "DB_URL") String dbUrl) {
}

record Server(
        String host,
        @Konfig.Json(name = "listen.port") int port,
        @Konfig.Json(name = "admin.port", relative = false) int adminPort) {
}
```

- 어노테이션: `@Konfig.Json`, `@Konfig.Yaml`, `@Konfig.Toml`, `@Konfig.Xml`, `@Konfig.Properties`, `@Konfig.SystemEnv`. 한 필드에는 하나만 붙일 수 있습니다.
- 어노테이션 필드는 지정한 포맷의 source에서만 값을 받습니다. 키는 같은 포맷의 템플릿에 선언되어 있어야 합니다.
- 키는 `name` → 어노테이션 `locator` → KonfigLoader의 포맷별 locator 순서로 정합니다. `name`을 생략하면 locator로 키를 찾습니다(아래 "키 탐색: Locator").
- `relative`(기본값 `true`)이면 필드를 담은 객체의 경로 기준, `false`이면 템플릿 루트 기준 경로입니다. 키에 `.`이 포함되면 남은 경로 전체를 하나의 키로 먼저 찾고, 없으면 첫 `.` 앞 세그먼트로 내려가 같은 규칙을 반복합니다.
- `@Konfig.SystemEnv`는 `env("APP")` 같은 접두사를 적용하지 않습니다. 이름은 `.env` 템플릿에 같은 이름으로 선언되어 있어야 합니다. 환경 변수에는 `locator` 속성이 없습니다.
- 한 키에는 필드 하나만 묶을 수 있고, 같은 키를 여러 템플릿에 선언할 수 없습니다(키 점유 규칙).
- 상위 객체 키는 템플릿에 없어도 됩니다. 컬렉션 원소 타입 안의 필드에는 아직 어노테이션을 쓸 수 없습니다.

### 값 deserializer

`deserializer` 속성으로 값을 직접 변환할 수 있습니다. 포맷별 인터페이스를 구현하면 해당 포맷의 원본 노드를 받습니다.

| 포맷 | 인터페이스 | 받는 값 |
| --- | --- | --- |
| JSON | `JsonDeserializer<T>` | Jackson `JsonNode` |
| YAML | `YamlDeserializer<T>` | Jackson `JsonNode` |
| TOML | `TomlDeserializer<T>` | Jackson `JsonNode` |
| XML | `XmlDeserializer<T>` | `org.w3c.dom.Element` |
| Properties | `PropertiesDeserializer<T>` | `String` 또는 하위 키로 만든 Map/List |
| 환경 변수 | `SystemEnvDeserializer<T>` | `String` |

```java
public final class DurationDeserializer implements JsonDeserializer<Duration> {
    @Override
    public Duration deserialize(JsonNode node) {
        return Duration.parse(node.asText());
    }
}

record PaymentConfig(@Konfig.Json(deserializer = DurationDeserializer.class) Duration settlementCycle) {
}
```

포맷 전체의 기본 deserializer는 `builder.json.setDeserializer(...)`처럼 소스 그룹에서 바꿀 수 있습니다. 어노테이션에서 deserializer를 지정하지 않은 필드(기본값 `InheritDeserializer`)에 적용되며, 결과가 필드 타입이 아니면 기본 변환을 거칩니다. 적용 순서는 어노테이션 deserializer → 소스 그룹 deserializer → 기본 deserializer입니다. 어노테이션에 `JsonDefaultDeserializer` 같은 기본 구현을 명시하면 소스 그룹 설정과 무관하게 기본 구현을 씁니다.

```java
builder.json.setDeserializer(node -> node.isTextual()
        ? node.asText().trim()
        : JsonDefaultDeserializer.INSTANCE.deserialize(node));
```

전역 기본값은 `Konfig.Settings`에서 바꿀 수 있습니다. Builder는 생성될 때 전역 설정을 복사하므로, 기동 초기에 설정해 두면 이후 만들어지는 모든 로더에 적용됩니다.

```java
Konfig.Settings.json.setLocator(KebabCaseLocator.INSTANCE);
Konfig.Settings.systemEnv.setDelimiter("__");
```

소스 그룹(`property`, `env`, `json`, `yaml`, `toml`, `xml`)의 설정 메서드는 `setLocator`, `setDeserializer`, `setDelimiter`(Properties, 환경 변수)입니다.

deserializer의 `T`가 필드 타입과 맞지 않으면 호환성 검사에서 오류가 발생합니다. deserializer를 지정한 필드는 객체 타입이어도 되고, 템플릿 키가 객체여도 됩니다. deserializer와 locator 구현은 `INSTANCE` 정적 필드나 인자 없는 생성자를 가져야 합니다.

## 설정 소스

builder는 템플릿, 클래스 이름, validator, 포맷별 locator·deserializer·구분자 같은 계약만 정의합니다. 값을 읽는 source는 `build()`로 만든 `KonfigLoader`에 추가합니다. `KonfigLoader`는 불변이라 source 메서드는 source를 덧붙인 복사본을 반환합니다. 생성 접근자가 반환하는 로더도 같습니다.

```java
KonfigLoader<AppConfig> loader = Konfig.builder(AppConfig.class)
        .templates("konfig/app.yaml", "konfig/app.env")
        .build();

AppConfig config = loader
        .resource("defaults/app.yaml")
        .file("config/production.yaml")
        .env()
        .build();
```

| source | 로더 메서드 | 기본 키 예시 |
| --- | --- | --- |
| 파일 | `file("config/application.yaml")`, `file(Path)` | 확장자로 포맷 선택(`.yaml`/`.yml`, `.json`, `.toml`, `.xml`, `.properties`) |
| 클래스패스 리소스 | `resource("defaults/application.yaml")` | dependency JAR 내부 리소스 |
| 문자열 | `json(text)`, `yaml(text)`, `toml(text)`, `xml(text)` | `{"server":{"host":"localhost"}}` |
| `Properties` 객체 | `properties(properties)` | `server.host` |
| 환경 변수 전체 | `env()` | `SERVER_HOST` |
| 접두사가 있는 환경 변수 | `env("APP")` | `APP_SERVER_HOST` |
| 환경 변수 적용 취소 | `clearEnv()` | 앞서 적용한 환경 변수 값을 취소 |

source는 추가한 순서대로 적용되고, 뒤 source가 값을 덮어씁니다. JSON 문서의 최상위 값은 객체여야 하며, YAML은 최상위 매핑을 사용해야 합니다. XML의 루트 요소는 문서 래퍼로 취급되어 객체 경로에는 포함되지 않습니다.

`resource(...)`는 설정 클래스의 classloader에서 리소스를 찾습니다. 경로는 클래스패스 루트 기준이며, 앞의 `/`는 생략할 수 있습니다. 템플릿 경로도 같은 규칙을 따릅니다.

### 환경 변수 선택과 초기화

- `env()`는 설정 객체의 속성명과 일치하는 환경 변수를 접두사 제한 없이 읽습니다.
- `env("APP")`는 이름 앞에 접두사를 붙여 읽습니다. 기본 이름 규칙에서는 `APP_SERVER_HOST`가 `server.host`에 대응합니다.
- `clearEnv()`는 해당 호출보다 앞서 적용한 환경 변수 값을 취소합니다. 다른 source의 값은 유지되고, 이후 추가한 환경 변수 source는 정상 적용됩니다.

## 키 탐색: Locator

Properties는 기본 구분자로 `.`을 사용하고, 환경 변수는 `_`를 사용합니다. 두 소스의 구분자는 변경할 수 있습니다. 구분자는 엔진이 경로 조각을 이을 때만 쓰며, locator는 구분자를 다루지 않습니다.

```java
builder.property.setDelimiter("/");
builder.env.setDelimiter("_");

AppConfig config = builder.build()
        .file("config/application.properties")
        .env("APP")
        .build();
```

locator는 필드의 Java 속성 경로(예: `server.listen.port`)로 템플릿과 source에서 노드를 찾습니다. 같은 locator를 템플릿에 적용해 노드가 찾히면 선언된 필드이고, source에 적용해 찾은 노드를 deserializer에 넘깁니다.

| 포맷 | 인터페이스 | 형태 |
| --- | --- | --- |
| JSON, YAML, TOML | `JsonLocator`, `YamlLocator`, `TomlLocator` | `JsonNode locate(String propertyPath, JsonNode root)` |
| XML | `XmlLocator` | `Element locate(String propertyPath, Element root)` |
| Properties | `PropertiesLocator` | `String locate(String propertyPath, Map<String, String> properties)` — 값이 아니라 키를 반환 |

못 찾으면 `null`을 반환합니다. 기준 노드는 항상 문서 루트입니다.

이름 규칙만 바꾸는 경우는 `NamingLocator`를 씁니다. 필드 이름 한 조각만 바꾸면 경로 조각 분리와 연결은 엔진이 합니다. 기본 제공 구현은 `ExactLocator`(기본값), `KebabCaseLocator`(`serviceName` → `service-name`), `UpperSnakeCaseLocator`(환경 변수 기본값)이며, `NamingLocator.of(name -> ...)`로 직접 만들 수 있습니다. 이때 템플릿에 적힌 철자만 인정하며 다른 표기는 거부됩니다.

```java
builder.json.setLocator(KebabCaseLocator.INSTANCE);

record AppConfig(
        @Konfig.Json(locator = LegacyPort.class) int port) {
}

final class LegacyPort implements JsonLocator {
    @Override
    public JsonNode locate(String propertyPath, JsonNode root) {
        JsonNode node = root.at("/legacy/server/port");
        return node.isMissingNode() ? null : node;
    }
}
```

- 사용자 locator는 템플릿과 source에서 같은 위치를 가리켜야 합니다. source 키가 템플릿에 선언됐는지는 템플릿에서 찾은 위치를 기준으로 검증합니다.
- 컬렉션 원소 안의 필드 이름에는 `NamingLocator`의 이름 규칙만 적용됩니다. 사용자 locator를 포맷 전체에 설정하면 원소 안 필드는 이름 그대로 찾습니다.
- 환경 변수는 이름 규칙(`env.setLocator(NamingLocator)`)과 구분자만 설정합니다. 기본값 `UpperSnakeCaseLocator`는 `server.maxConnections`를 `SERVER_MAX_CONNECTIONS`로 바꿉니다. 특정 변수는 `@Konfig.SystemEnv(name = "...")`로 지정합니다. `.env` 템플릿에는 prefix 없는 이름을 선언하며, 로더의 `env("APP")` 접두사는 실행 시 이름 앞에 그대로 붙습니다.

## Jakarta Bean Validation

Spec이 구체적인 설정 타입을 반환하면 기본 Hibernate Validator가 Jakarta Bean Validation 제약을 자동으로 검증합니다. 제약 위반이 있으면 `ConstraintViolationException`이 발생합니다. 제약이 없는 클래스는 검증을 건너뜁니다. 중첩 객체의 제약도 검사하려면 중첩 속성에 `@Valid`를 지정합니다.

```java
package com.example;

import io.github.magicsleeve.konfig.Konfig;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

@Konfig.Configuration
public class AppSpec {
    public KonfigLoader<AppConfig> appConfig() {
        KonfigLoader.Builder<AppConfig> builder = Konfig.builder(AppConfig.class);
        builder.template("application.yaml");
        return builder.build();
    }

    public record AppConfig(@Valid Server server) {
        public record Server(@NotBlank String host) {}
    }
}

class Application {
    AppConfig load() throws Exception {
        return com.example.konfig.AppSpec.appConfig().build();
    }
}
```

Konfig runtime에는 Jakarta Validation API와 Hibernate Validator가 포함됩니다. 다른 구현체나 설정을 사용해야 하면 `builder.setValidator(validator)`로 Validator를 전달해 기본 validator를 대체할 수 있습니다.

## 타입과 컬렉션

중첩 POJO와 record를 지원합니다. 기본 타입과 래퍼, 문자열, enum, `BigInteger`, `BigDecimal` 등의 값은 설정 문자열에서 변환됩니다. record의 누락된 기본 타입 값은 Java 기본값을 사용하고, 누락된 참조 타입 값은 `null`입니다.

배열과 `List<T>`도 사용할 수 있습니다. `List`는 구체적인 요소 타입을 선언해야 합니다.

- Properties의 배열 및 단순 `List` 값은 쉼표로 구분합니다. 예: `ports=80,443`
- Properties의 `List<POJO>`는 인덱스 키를 사용합니다. 예: `servers.0.name=first`
- JSON과 YAML은 배열/시퀀스를 사용합니다.
- XML은 반복 요소를 사용합니다. 예: `<servers><server>...</server><server>...</server></servers>`

예를 들어 JSON, YAML의 `List<POJO>` 값은 다음과 같은 구조입니다.

```yaml
servers:
  - name: first
    port: 8080
  - name: second
    port: 9090
```

컬렉션 값도 다른 값처럼 뒤의 source가 통째로 교체합니다. 원소 단위로 합치지 않습니다. 템플릿끼리의 키 충돌은 오류지만, source에서 값을 읽는 것은 항상 덮어쓰기입니다.

`Map<String, V>` 속성도 사용할 수 있습니다. 템플릿에는 `Map<String, V>` 타입이나 `$key` 표기로 값 타입만 선언하며, source의 엔트리 키는 자유롭게 넣을 수 있습니다. 각 값은 선언한 값 타입으로 검증합니다. Map 키는 `String`이어야 하고 값 타입은 구체적으로 선언해야 합니다. Map도 리스트처럼 뒤의 source가 통째로 교체합니다(엔트리 병합 없음).

```yaml
fees: Map<String, Double>
```

```java
record PaymentConfig(Map<String, Double> fees) {
}
```

원시 `List`와 와일드카드 요소 타입은 지원하지 않습니다. 생성 record는 Map 속성을 만들지 않습니다. 템플릿으로 정의한 설정을 최상위 `Map<String, Object>` 반환값으로 받는 것은 지원합니다.

## 배포

| 산출물 | 저장소 | 태스크 |
| --- | --- | --- |
| `io.github.magicsleeve:konfig-runtime` | Maven Central | `./gradlew :runtime:publishAndReleaseToMavenCentral` |
| `io.github.magicsleeve.konfig` (`io.github.magicsleeve:konfig-gradle-plugin`) | Gradle Plugin Portal | `./gradlew :plugins:konfig-gradle-plugin:publishPlugins` |

Gradle Plugin Portal은 SNAPSHOT 버전을 받지 않으므로 정식 버전으로 배포합니다. Gradle 플러그인이 runtime에 의존하므로 runtime을 먼저 배포합니다. 인증 정보는 `~/.gradle/gradle.properties`나 `ORG_GRADLE_PROJECT_<이름>` 환경 변수로 넘깁니다.

```properties
mavenCentralUsername=<Central Portal 사용자 토큰 이름>
mavenCentralPassword=<Central Portal 사용자 토큰 비밀번호>
signingInMemoryKey=<ASCII armor 형식 GPG 비밀 키>
signingInMemoryKeyPassword=<GPG 키 비밀번호>
gradle.publish.key=<Plugin Portal API key>
gradle.publish.secret=<Plugin Portal API secret>
```

`signingInMemoryKey`가 있을 때만 서명합니다. Maven Central 정식 배포에는 서명이 필요합니다.

## 라이선스

[MIT](LICENSE)

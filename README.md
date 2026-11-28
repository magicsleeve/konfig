# Konfig

Konfig는 Properties, 환경 변수, JSON, YAML, TOML, XML 설정 소스에서 Java 설정 객체를 생성하는 라이브러리입니다. `@Konfig.Configuration` Spec과 템플릿으로 record를 생성하고, 여러 런타임 소스를 추가하면 뒤에 추가한 소스의 값이 앞선 값을 덮어씁니다.

## 요구 사항

- Java 21 이상

## 프로젝트 구성

Konfig는 설정 템플릿을 기준으로 Java 설정 타입을 만들고, 런타임에 여러 설정 소스를 해당 타입에 바인딩합니다. 저장소는 다음 세 모듈로 구성됩니다.

| 모듈 | 역할 |
| --- | --- |
| `runtime` | `Konfig` API, 설정 소스 로더, Jakarta Bean Validation, annotation processor를 제공하는 런타임 라이브러리 |
| `plugins/gradle` | `src/konfig/java` Spec과 main source tree에서 자동 탐지한 Spec을 선행 컴파일하는 Gradle 플러그인 |
| `plugins/maven` | Maven에서 Spec을 먼저 컴파일하고 main 컴파일에 annotation processor를 연결하는 확장 플러그인 |

빌드 흐름은 Spec과 템플릿을 먼저 읽어 설정 record 및 Spec 패키지 아래 `konfig` 접근자 클래스를 생성하고, 애플리케이션 컴파일 시 생성 타입을 사용하게 하는 방식입니다. 런타임에는 접근자가 Spec을 등록하고, `build()`가 호출될 때 설정 소스를 순서대로 읽어 객체를 생성하고 검증합니다. 등록 정보는 재사용하지만 설정 객체의 로드 결과는 캐싱하지 않습니다.

## 저장소에서 빌드

저장소를 체크아웃하고 JDK 21 이상을 사용해 다음 명령을 실행합니다.

```shell
./gradlew build
```

모듈별 산출물은 `runtime/build/libs`, `plugins/gradle/build/libs`, `plugins/maven/build/libs`에 생성됩니다. 샘플 프로젝트는 `samples/gradle`과 `samples/maven`에 있습니다. 현재 버전은 `0.1.0-SNAPSHOT`이며, Gradle 설정에는 Maven Central 또는 Gradle Plugin Portal 배포가 구성되어 있지 않습니다. 아래 설치 예시의 좌표는 게시된 최신 버전을 가리키지 않습니다. 외부 프로젝트에서 사용하려면 모듈을 로컬 또는 사내 Maven 저장소에 게시하고, Gradle 플러그인도 해당 빌드에서 사용할 수 있도록 설정해야 합니다.

두 샘플은 반환 타입별로 예제를 구성합니다. `Konfig.ValueObject<?>`에서 생성되는 record, 선언한 `ServerConfig` record, `Map<String, Object>` 반환 예제가 있습니다. 각 Spec은 YAML·JSON·TOML·Properties·XML 템플릿을 함께 지정합니다. main에서는 클래스패스 리소스와 환경 변수 source를 순서대로 섞어 적용합니다. 이후 source가 앞 source의 같은 키 값을 덮어씁니다.

샘플의 설정 값은 `src/main/resources/konfig/`와 `src/main/resources/config/`에 두고 `.resource(...)`로 읽습니다. Gradle 샘플은 `run` 작업에서 환경 변수 예제를 설정합니다. 저장소 루트에서 `./gradlew publishToMavenLocal`을 실행한 뒤 샘플을 실행할 수 있습니다.

```shell
./gradlew publishToMavenLocal
./gradlew -p samples/gradle run
SERVER_HOST=from-environment SERVER_PORT=9090 mvn -f samples/maven/pom.xml compile exec:java
```

## 설치

원격 저장소 배포 설정은 아직 없습니다. `runtime` 모듈(`io.github.emuggie:konfig-runtime`)이 런타임 API와 annotation processor를 제공합니다. Gradle은 `src/konfig/java`와 main source tree에서 Spec을 찾아 선행 컴파일합니다. Maven 플러그인의 기본 Spec 경로는 `src/konfig/java`이며, `specSourceDirectory`와 `specResourceDirectory`로 바꿀 수 있습니다.

### Gradle

`plugins/gradle` 모듈의 `io.github.emuggie.konfig` 플러그인을 적용합니다. Gradle 플러그인은 `src/main/java`에서 `@Konfig.Configuration`이 붙은 Spec을 자동으로 찾아 먼저 컴파일하므로, main 클래스와 Spec을 같은 소스 디렉터리에 둘 수 있습니다. 기존처럼 `src/konfig/java`에 Spec을 분리해 두는 구성도 지원합니다.

```kotlin
plugins {
    id("io.github.emuggie.konfig")
}

dependencies {
    implementation("io.github.emuggie:konfig-runtime:<version>")
}
```

### Maven

`plugins/maven` 모듈의 `konfig-maven-plugin`을 `<extensions>true</extensions>`로 선언합니다. 실행 바인딩과 컴파일러 설정은 플러그인이 자동으로 추가합니다.

```xml
<dependencies>
  <dependency>
    <groupId>io.github.emuggie</groupId>
    <artifactId>konfig-runtime</artifactId>
    <version><!-- version --></version>
  </dependency>
</dependencies>

<build>
  <plugins>
    <plugin>
      <groupId>io.github.emuggie</groupId>
      <artifactId>konfig-maven-plugin</artifactId>
      <version><!-- version --></version>
      <extensions>true</extensions>
    </plugin>
  </plugins>
</build>
```

- `konfig:prepare`가 `process-resources` 단계에서 기본 경로 `src/konfig/java`를 `target/konfig-classes`로 컴파일하고 `src/konfig/resources`를 복사한 뒤, 결과를 `target/classes`에도 복사합니다. `specSourceDirectory`와 `specResourceDirectory`를 지정해 경로를 변경할 수 있습니다. 그래서 main 코드가 Spec 타입을 참조할 수 있고 JAR에도 포함됩니다.
- main 컴파일(`default-compile`)에 processor 옵션, `annotationProcessorPaths`의 `konfig-runtime`, `proc=full`을 추가합니다. 사용자가 지정한 `compilerArgs`, `annotationProcessorPaths`, `proc`은 유지됩니다.
- `annotationProcessorPaths`를 지정하면 javac는 classpath에서 processor를 찾지 않습니다. Lombok 같은 다른 annotation processor는 `annotationProcessorPaths`에 명시해야 합니다.
- Spec이나 템플릿이 바뀌면 main 컴파일을 다시 수행해 record와 접근자를 갱신합니다. 바뀌지 않으면 Spec 컴파일을 건너뜁니다.
- Maven이 JDK에서 실행되어야 합니다. Spec은 `maven.compiler.release`(없으면 `maven.compiler.source`/`target`)와 `project.build.sourceEncoding`으로 컴파일합니다.

## 빠른 시작

기본 구성에서는 Spec을 `src/konfig/java`에, 템플릿을 `src/konfig/resources`에 둡니다. 플러그인은 Spec을 먼저 컴파일한 다음 템플릿에서 record를 생성합니다. 샘플처럼 main 디렉터리를 사용하려면 `specSourceDirectory`와 `specResourceDirectory`를 지정합니다.

```java
package com.example;

import io.github.emuggie.konfig.Konfig;

@Konfig.Configuration
public class AppSpec {
    public Konfig.ValueObject<?> appConfig() {
        Konfig.ValueObject.Builder<?> builder = Konfig.ValueObject.builder();
        builder.template("application.yaml");
        return builder.build();
    }
}
```

`src/konfig/resources/application.yaml`의 키와 타입으로 `com.example.konfig.AppConfig` record가 생성됩니다. 템플릿 경로는 classpath 루트 기준이며, 빌드 시에는 `src/konfig/resources`에서, 런타임에는 JAR 안의 리소스에서 같은 경로로 읽습니다. 함께 `com.example.konfig.AppSpec` 접근자가 생성되며, 런타임에는 이 접근자로 설정에 접근합니다. 실제 입력 source는 접근자 반환값에 지정합니다.

```java
AppConfig config = AppSpec.appConfig()
        .file("config/application.yaml")
        .file("config/application.properties")
        .env()
        .build();
```

템플릿은 `.yaml`, `.yml`, `.json`, `.toml`, `.properties`, `.xml`, `.env` 파일을 지원합니다. 런타임 파일과 리소스는 YAML, JSON, TOML, XML, Properties 포맷을 지원하며 `.file(...)`과 `.resource(...)`가 확장자로 포맷을 선택합니다. TOML 문자열은 `builder.toml.string(...)`으로 전달할 수 있습니다. `.env` 템플릿은 `KEY=value` 형식이며 환경 변수 이름의 구분자를 속성 경로로 변환합니다. 예를 들어 `SERVER_HOST=localhost`는 `server.host` 필드가 됩니다. `env.prefix(...)`를 지정해도 템플릿 이름에서 prefix를 제거하지 않으며, 변수 치환은 수행하지 않습니다.

APT를 사용하는 Spec의 각 설정 메서드는 `builder.template(path)`로 템플릿을 하나 이상 등록해야 합니다. 템플릿이 없는 설정은 컴파일 오류입니다.

```java
package com.example;

import com.example.konfig.AppSpec;
import io.github.emuggie.konfig.Konfig;

public class Application {
    public static void main(String[] args) throws Exception {
        AppConfig config = AppSpec.appConfig().build();
        AppConfig overridden = AppSpec.appConfig()
                .file("config/override.yaml")
                .env()
                .build();
        System.out.println(config.server().host());
    }
}
```

이 예제에서는 `application.properties`가 먼저 적용되고, YAML이 그 값을 덮어쓸 수 있으며, `APP_` 접두사가 붙은 환경 변수가 마지막에 적용됩니다. 해당 필드의 값이 후속 소스에 없으면 앞선 소스의 값이 유지됩니다.

## 생성 접근자와 레지스트리

생성 record와 접근자는 기본적으로 Spec의 하위 `konfig` 패키지에 만들어집니다. 다른 패키지에 만들려면 `@Konfig.Configuration(basePackage = "com.example.model")`처럼 지정합니다. 메서드에 붙인 `basePackage`는 그 메서드의 생성 record에만 적용되고 클래스에 붙인 값보다 우선합니다. 접근자는 Spec 클래스마다 하나이므로 클래스에 붙인 `basePackage`를 따릅니다.

APT는 이 패키지에 Spec과 같은 이름의 접근자 클래스를 생성합니다. 예를 들어 `com.example.AppSpec`에는 `com.example.konfig.AppSpec`이 생성됩니다. 중첩 Spec은 바깥 클래스 이름을 이어 붙입니다(`Outer.InnerSpec` → `OuterInnerSpec`). 접근자 메서드는 Spec 메서드와 같은 이름의 정적 메서드이며, 타깃 타입이 지정된 `Konfig.ValueObject<T>`를 반환합니다.

```java
package com.example.konfig;

public final class AppSpec {
    private static final com.example.AppSpec SPEC = new com.example.AppSpec();

    public static io.github.emuggie.konfig.Konfig.ValueObject<com.example.konfig.AppConfig> appConfig()
            throws java.io.IOException, java.lang.ReflectiveOperationException {
        return io.github.emuggie.konfig.Konfig.valueObject(
                com.example.AppSpec.class, "appConfig", com.example.konfig.AppConfig.class,
                SPEC.appConfig(), true);
    }
}
```

- 런타임 코드는 Spec을 문자열이나 패키지 스캔이 아니라 클래스 참조로 가리키므로, Spec이나 메서드가 없으면 컴파일 오류가 납니다. 의존 라이브러리의 접근자도 라이브러리 JAR에 함께 포함됩니다.
- 생성 접근자는 Spec 인스턴스를 정적 필드에 한 번 저장하고, Spec 메서드를 직접 호출합니다. 따라서 IDE에서 생성 접근자와 Spec 메서드 사이의 사용 위치를 찾을 수 있고, 메서드 시그니처가 바뀌면 컴파일 오류로 드러납니다. 정적 Spec 메서드는 인스턴스 필드 없이 직접 호출합니다.
- 접근자가 전달한 설정 정의는 레지스트리에 등록됩니다. 등록 시 타깃 클래스 존재 여부와 템플릿 호환성(사용자가 클래스를 지정한 경우)을 검사하고, 이후에는 최초 등록된 설정 정의를 재사용합니다.
- 기동 시 일괄 검증이 필요하면 `Konfig.register(AppSpec.class, ...)`를 호출합니다. 플러그인 없이 사용할 때도 `Konfig.register`와 `Konfig.valueObject`를 직접 호출하면 됩니다.
- `@Konfig.Configuration`이 없는 클래스는 등록할 수 없습니다.
- 레지스트리는 설정 정의만 재사용합니다. `build()`는 호출할 때마다 소스에서 값을 다시 읽으며, 로드 결과는 캐싱하지 않습니다.

접근자가 반환하는 `ValueObject`는 불변입니다. `.file(...)`, `.resource(...)`, `.env()`는 소스를 추가한 복사본을 반환하고, `.build()`는 값을 적용한 뒤 Jakarta Bean Validation을 실행해 설정 객체를 반환합니다.

템플릿은 앱 설정의 계약입니다. 앱이 읽는 모든 키는 필수 여부와 관계없이 템플릿에 선언되어야 하며, 환경 변수만 읽는 설정도 `.env` 템플릿을 지정해야 합니다. 템플릿은 키별 타입과 선언된 입력 포맷도 정합니다. JSON 템플릿에 선언된 키의 값은 JSON source에서 와야 하며, 같은 키의 YAML 값은 타입과 내용이 맞더라도 `.build()`에서 거부됩니다. 키가 없거나 값 타입이 맞지 않는 경우도 예외가 발생합니다.

템플릿 값은 초기값으로도 쓰입니다. `build()`는 템플릿 값을 먼저 적용한 뒤 추가한 source 순서대로 덮어씁니다. 타입 키워드(`DateTime`, `Date`, `Time`, `Instant`)와 `null`은 초기값을 두지 않는다는 뜻이라 적용하지 않습니다. 템플릿이 채운 컬렉션은 이후 source가 통째로 교체할 수 있으며, Map 필드의 템플릿 예시 엔트리는 source의 엔트리와 합쳐집니다. 생성 record에서 `null`로 선언한 키는 `String` 타입이 됩니다.

키 어노테이션이 없는 필드의 키는 전체 템플릿 중 한 곳에만 선언해야 합니다. 템플릿 파일만 보고 값이 어디서 오는지 알 수 있게 하기 위해서입니다. 같은 값 키가 여러 템플릿에 있으면 annotation processor와 런타임 등록 시 오류가 발생합니다. 객체 키는 하위 키가 겹치지 않으면 여러 템플릿에 나눠 선언할 수 있으며 하나의 객체로 합쳐집니다. 같은 키를 한 템플릿은 객체로, 다른 템플릿은 값으로 선언하면 오류입니다.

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
- 키는 `name` → 어노테이션 `converter` → ValueObject의 포맷별 converter 순서로 정합니다. `name`을 생략하면 필드 이름을 converter로 바꾼 키를 씁니다.
- `relative`(기본값 `true`)이면 필드를 담은 객체의 경로 기준, `false`이면 템플릿 루트 기준 경로입니다. 키에 `.`이 포함되면 남은 경로 전체를 하나의 키로 먼저 찾고, 없으면 첫 `.` 앞 세그먼트로 내려가 같은 규칙을 반복합니다.
- `@Konfig.SystemEnv`는 `env.prefix(...)`를 적용하지 않습니다. 이름은 `.env` 템플릿에 같은 이름으로 선언되어 있어야 합니다.
- 여러 필드를 같은 키에 묶을 수 있으며, 같은 키를 여러 템플릿에 선언한 경우에도 그 키에 묶인 필드가 모두 어노테이션을 가지면 허용됩니다.
- 상위 객체 키는 템플릿에 없어도 됩니다. 컬렉션 원소 타입 안의 필드에는 아직 어노테이션을 쓸 수 없습니다.

### 값 deserializer

`deserializer` 속성으로 값을 직접 변환할 수 있습니다. 포맷별 인터페이스를 구현하면 해당 포맷의 원본 노드를 받습니다.

| 포맷 | 인터페이스 | 받는 값 |
| --- | --- | --- |
| JSON | `JsonDeserializer<T>` | Jackson `JsonNode` |
| YAML | `YamlDeserializer<T>` | SnakeYAML이 읽은 Java 값 |
| TOML | `TomlDeserializer<T>` | tomlj 값(`TomlTable`, `TomlArray`, 스칼라) |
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

deserializer의 `T`가 필드 타입과 맞지 않으면 호환성 검사에서 오류가 발생합니다. deserializer를 지정한 필드는 객체 타입이어도 되고, 템플릿 키가 객체여도 됩니다. deserializer와 converter 구현은 `INSTANCE` 정적 필드나 인자 없는 생성자를 가져야 합니다.

## 설정 소스

| 소스 | 사용법 | 기본 키 예시 |
| --- | --- | --- |
| Properties 파일 | `builder.property.file("application.properties")` | `server.host=localhost` |
| `Properties` 객체 | `builder.property.property(properties)` | `server.host` |
| 환경 변수 전체 | `builder.env.all()` | `SERVER_HOST` |
| 접두사가 있는 환경 변수 | `builder.env.prefix("APP")` | `APP_SERVER_HOST` |
| 환경 변수 사용 안 함 | `builder.env.none()` | 이전 환경 변수 적용을 취소 |
| 클래스패스 리소스 | `builder.resource("config/application.xml")` | dependency JAR 내부 리소스 |
| JSON 파일/문자열 | `builder.json.file("application.json")` 또는 `builder.json.string(jsonText)` | `{"server":{"host":"localhost"}}` |
| YAML 파일/문자열 | `builder.yaml.file("application.yaml")` 또는 `builder.yaml.string(yamlText)` | `server:` 아래 `host:` |
| XML 파일/문자열 | `builder.xml.file("application.xml")` 또는 `builder.xml.string(xmlText)` | `<server><host>localhost</host></server>` |
| TOML 파일/문자열 | `builder.toml.file("application.toml")` 또는 `builder.toml.string(tomlText)` | `[server]` 아래 `host = "localhost"` |

`file`은 `String` 경로와 `Path`를 모두 받습니다. JSON 문서의 최상위 값은 객체여야 하며, YAML은 최상위 매핑을 사용해야 합니다. XML의 루트 요소는 문서 래퍼로 취급되어 객체 경로에는 포함되지 않습니다.

`resource(...)`는 설정 클래스의 classloader에서 리소스를 찾아 YAML, JSON, TOML, XML, Properties 값을 읽습니다. 경로는 클래스패스 루트 기준이며, 앞의 `/`는 생략할 수 있습니다. 템플릿 경로도 같은 규칙을 따릅니다.

JSON, YAML, XML 설정은 `string(...)`에 직접 전달할 수 있으며, 파일 소스와 마찬가지로 추가한 순서대로 적용됩니다.

### 환경 변수 선택과 초기화

- `all()`은 설정 객체의 속성명과 일치하는 환경 변수를 접두사 제한 없이 읽습니다.
- `prefix("APP")`는 해당 접두사로 시작하는 속성 경로만 읽습니다. 기본 환경 변수 변환에서는 `APP_SERVER_HOST`가 `server.host`에 대응합니다.
- `none()`은 해당 호출보다 앞서 적용한 환경 변수 값을 취소합니다. 앞서 적용한 다른 소스의 값은 유지됩니다. `none()` 이후 추가한 환경 변수 소스는 정상적으로 적용됩니다.

호출 순서는 소스 적용 순서에도 반영됩니다. 따라서 `builder.env.all().none()`은 환경 변수를 읽은 뒤 그 적용을 취소합니다.

## 속성명 변환

Properties는 기본 구분자로 `.`을 사용하고, 환경 변수는 `_`를 사용합니다. 두 소스의 구분자와 이름 변환기는 변경할 수 있습니다.

```java
builder.property
        .delimiter("/")
        .file("config/application.properties");

builder.env
        .delimiter("_")
        .prefix("APP");
```

키는 항상 속성 이름에서 템플릿 키 방향으로 계산하고, 템플릿과 source에서 그 키를 그대로 찾습니다. JSON과 YAML은 기본적으로 파일의 키와 POJO 속성명이 정확히 일치해야 합니다. camelCase 속성을 kebab-case 키로 읽으려면 변환기를 명시합니다. 이때 템플릿에 적힌 철자(예: `service-name`)만 인정하며 `service_name` 같은 다른 표기는 거부됩니다.

```java
import io.github.emuggie.konfig.converter.CamelCasePropertyNameConverter;

builder.json
        .converter(CamelCasePropertyNameConverter.INSTANCE)
        .file("config/application.json");
```

같은 변환기는 `builder.yaml.converter(...)`에도 사용할 수 있습니다. XML은 기본 속성명 변환기를 사용하며, XML, YAML, JSON에는 구분자 설정이 없습니다.

사용자 정의 변환기는 `PropertyNameConverter`(`toPropertyKey`: 속성 이름 → 키) 또는 `SystemEnvNameConverter`를 구현하고 소스의 `converter(...)`에 전달합니다. `.env` 템플릿에는 prefix 없는 이름을 선언하며, `env.prefix(...)`는 실행 시에만 붙습니다.

## Jakarta Bean Validation

Spec이 구체적인 설정 타입을 반환하면 기본 Hibernate Validator가 Jakarta Bean Validation 제약을 자동으로 검증합니다. 제약 위반이 있으면 `ConstraintViolationException`이 발생합니다. 제약이 없는 클래스는 검증을 건너뜁니다. 중첩 객체의 제약도 검사하려면 중첩 속성에 `@Valid`를 지정합니다.

```java
package com.example;

import io.github.emuggie.konfig.Konfig;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

@Konfig.Configuration
public class AppSpec {
    public Konfig.ValueObject<AppConfig> appConfig() {
        Konfig.ValueObject.Builder<AppConfig> builder = Konfig.ValueObject.builder(AppConfig.class);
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

Konfig runtime에는 Jakarta Validation API와 Hibernate Validator가 포함됩니다. 다른 구현체나 설정을 사용해야 하면 `builder.validator(validator)`로 Validator를 전달해 기본 validator를 대체할 수 있습니다.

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

컬렉션 값은 하나의 source에서만 받을 수 있습니다. 앞선 source가 이미 채운 컬렉션을 뒤의 source가 다시 채우면 덮어쓰지 않고 오류가 발생합니다. 컬렉션 밖의 값은 뒤의 source가 덮어씁니다.

`Map<String, V>` 속성도 사용할 수 있습니다. 템플릿에서 Map 아래에 적은 키는 값 타입의 예시로만 쓰이며, 실제 source에는 템플릿에 없는 키를 넣을 수 있습니다. 각 값은 템플릿의 첫 번째 예시 값의 타입으로 검증합니다. Map 키는 `String`이어야 하고 값 타입은 구체적으로 선언해야 합니다. Map 엔트리는 source마다 합쳐지며, 같은 키는 뒤의 source가 덮어씁니다.

```yaml
fees:
  card: 1.5
```

```java
record PaymentConfig(Map<String, Double> fees) {
}
```

원시 `List`와 와일드카드 요소 타입은 지원하지 않습니다. 생성 record는 Map 속성을 만들지 않습니다. 템플릿으로 정의한 설정을 최상위 `Map<String, Object>` 반환값으로 받는 것은 지원합니다.

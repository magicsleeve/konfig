# Konfig 설계 및 의사결정 문서

이 문서는 `konfig`의 재설계 방향과, 구현 중 내린 설계 결정 및 **다음 세션에서 확인/결정해야 할 미결 사항**을 관리합니다.

---

## 1. 전체 아키텍처 개요

### 1.1 모듈 구조

```
:runtime       — 런타임 바인딩 엔진 + APT 프로세서 + 메인 Konfig 진입점
:plugins:gradle — Gradle 플러그인 (source set 및 코드 생성 설정, :runtime 의존)
:plugins:maven — Maven 플러그인 (Spec 선행 컴파일 + 컴파일러 설정, :runtime 비의존)
```

`:runtime` 단일 JAR이 두 가지 역할을 한다 (Lombok 방식):
- `annotationProcessor` 의존성 → APT 프로세서 실행 (빌드 타임 클래스 생성)
- `implementation` 의존성 → 런타임 바인딩 실행

### 1.2 핵심 흐름

```
[빌드 타임 — APT 프로세서]
  1. src/konfig/java Spec과 main source tree에서 자동 탐지한 Spec을 먼저 컴파일
  2. Spec 클래스 인스턴스화 → 메서드 호출 → Konfig.ValueObject 객체 수집
  3. Konfig.ValueObject.templatePaths()를 Spec classpath에서 읽어 템플릿 파싱
  4. 선언 타입은 호환성 검사, 선언 타입이 없으면 Java record 생성 → main 컴파일에 포함

[런타임 — Konfig 진입점]
  1. 사용자 코드가 APT 생성 접근자(`com.example.konfig.AppSpec.appConfig()`)를 호출
  2. 생성 접근자는 인스턴스 Spec을 정적 필드에 보관하고 해당 메서드를 직접 호출한다 (정적 Spec 메서드는 바로 호출)
  3. 전달된 ValueObject를 레지스트리에 등록하고 타깃 클래스·템플릿 호환성을 검증한다. 이후 최초 등록된 정의를 재사용
  4. 반환된 타입 지정 ValueObject에 필요하면 파일/환경 소스를 추가한 복사본을 만들고 `build()`에서 로드·검증
```

### 1.3 Konfig.ValueObject 내 템플릿 vs 실제 파일 분리 원칙

`Konfig.ValueObject.Builder`는 **두 종류의 파일 경로**를 받는다:

| 역할 | 메서드 | 목적 |
|---|---|---|
| **템플릿 (스키마 정의 + 초기값)** | `.template(classpathPath)`, `.templates(classpathPaths...)` | APT 프로세서가 읽어 클래스 생성 / 런타임 등록 시 호환성 검사 / `build()` 시 초기값 적용 |
| **실제 설정 입력 (런타임 값)** | `.yaml.file()`, `.toml.file()`, `.resource()` 등 | 파일시스템 또는 classpath 리소스에서 런타임 값 로딩 |

템플릿은 키별 타입과 선언 포맷을 계약으로 정의한다. JSON 템플릿에 선언된 키는 JSON source로만 제공할 수 있다. `.build()`는 각 source에서 넘어온 키가 스키마에 있는지, 키에 허용된 포맷인지, 값의 타입이 맞는지 검증한다.

필드 키 어노테이션(2.8)이 없는 필드에 대응하는 키는 전체 템플릿 중 한 곳에만 선언되어야 한다. 사용자가 템플릿 파일만 보고 값이 어디서 오는지 알 수 있게 하기 위해서다. 여러 템플릿에 선언되면 APT와 런타임 등록 시 오류다. 중복 여부는 값을 가진 키(scalar, 컬렉션) 단위로 판단한다. 객체 키는 여러 템플릿에 나타나도 하위 키가 서로 다르면 중복이 아니며, 스키마 병합 시 하나의 객체로 합친다. 같은 키가 한 템플릿에서는 객체, 다른 템플릿에서는 값으로 선언되면 오류다. 같은 키를 여러 템플릿에 선언하려면 그 키에 묶이는 모든 필드에 포맷 어노테이션을 붙여 출처를 명시해야 한다. 어노테이션을 붙일 수 없는 생성 타입은 중복 선언이 곧 오류다.
- 변경 이력: 이전에는 중복 키를 경고로 허용하고 뒤에 지정한 템플릿의 타입 정보를 사용했으며, 다른 포맷 템플릿에도 같은 키가 있으면 그 포맷 source도 허용했다. 2.8 도입으로 위 규칙으로 대체했다
- 검사 위치: 사용자 타입은 호환성 검사(APT, 런타임 등록, 미등록 `build()`)에서, 생성 타입은 APT에서 검사한다. 생성 타입은 APT를 거쳐야만 만들어지므로 런타임 등록에서는 다시 검사하지 않는다

```java
@Konfig.Configuration
class MySpec {
    Konfig.ValueObject<?> appConfig() {
        Konfig.ValueObject.Builder<?> builder = Konfig.ValueObject.builder();
        builder.template("templates/base.yaml")
                .template("templates/extra.yaml");
        return builder.build();
    }
}
```

`configure(...)`는 Builder 옵션을 설정하는 커스터마이저다. Spec에는 템플릿을 지정하고, 실제 파일 입력은 반환된 ValueObject에 `.file(...)`을 호출해 추가한다. 실제 값 로드와 객체 생성은 `ValueObject.build()` 호출 시점에 이뤄진다. 템플릿으로 생성한 설정 모델은 최상위 `Map<String, Object>` 형태로도 반환할 수 있다.

```java
AppConfig config = com.example.konfig.MySpec.appConfig()
        .file("config/runtime.yaml")
        .resource("config/overrides.json")
        .build();
```

`.file(path)`는 실행 중인 프로세스의 파일시스템에서 읽으며, 상대 경로는 현재 작업 디렉터리를 기준으로 해석한다. 빌드 입력 디렉터리인 `src/main/resources/...`를 실행 경로로 쓰면 안 된다. `.resource(path)`는 타깃 클래스의 classloader에서 YAML, JSON, TOML, XML, Properties 리소스를 읽는다. 경로는 classpath 루트 기준이며, 패키징된 리소스나 의존 JAR에 포함된 설정 파일은 이 경로로 로드한다. 두 source 모두 확장자로 입력을 파싱하고, 키별로 선언된 템플릿 포맷과 타입을 검증한다.

템플릿 경로는 classpath 루트 기준이다. 빌드 시 APT는 konfig source set과 main resources를 포함한 runtime classpath에서, 런타임에는 Spec 클래스의 classloader에서 같은 경로로 읽는다. 따라서 템플릿은 JAR에 함께 패키징되어 배포 환경에서도 검증할 수 있다.

### 1.4 핵심 원칙: 템플릿은 앱 설정의 계약(pact)이다

이후 모든 설계는 이 원칙을 전제로 한다. 새 기능이 이 원칙과 충돌하면 원칙을 바꾸는 결정을 먼저 이 문서에 기록한다.

- **템플릿이 계약이다**: 앱이 읽는 모든 설정 키는 템플릿에 선언되어야 한다. 템플릿에 없는 키는 어떤 source에서도 읽을 수 없다
- **템플릿 값은 초기값이다**(결정): `build()`는 템플릿 값을 모든 source보다 먼저 적용하고, 이후 source가 덮어쓴다
  - 템플릿 값은 선언 포맷의 source로 취급한다. 어노테이션 필드도 같은 포맷 템플릿의 값을 초기값으로 받는다. `.env` 템플릿 값은 환경변수 초기값이다
  - 타입 키워드(`DateTime` 등)와 `null`은 초기값으로 적용하지 않는다. 기본값 없이 타입만 선언하는 표기다
  - 템플릿이 채운 컬렉션은 이후 source 하나가 통째로 교체할 수 있다. 컬렉션 중복 금지 규칙(2.5)은 템플릿 이후의 source끼리만 적용한다
  - Map 필드의 템플릿 예시 엔트리도 초기값이 되어 source 엔트리와 병합된다
  - 같은 템플릿 파일을 `.resource(...)`로 다시 읽을 필요가 없다
- **예외 없음**: 파일, classpath 리소스, 시스템 환경변수 모두 같다. 환경변수만 읽는 설정도 템플릿(`.env` 등)을 반드시 지정한다
- **모든 키를 포함**: 템플릿은 필수 키와 선택 키를 가리지 않고 앱이 쓰는 모든 키를 담는다. 검증(키 존재, 포맷, 타입)도 필수 여부와 무관하게 모든 키에 적용한다. 필수 여부는 템플릿이 아니라 실제 값 source를 지정하는 시점의 관심사다(4.8 reminder)
- **포맷도 계약의 일부다**: 키가 어떤 포맷의 템플릿에 선언되었는지가 그 키를 제공할 수 있는 source 포맷을 정한다. JSON으로 쓰기로 한 키를 YAML에 쓰는 실수를 잡아내는 것이 목적이다
- **1 source - 1 result**: 하나의 값은 하나의 source 정의에서 하나의 결과로 이어진다. 한 필드가 여러 포맷/키에서 값을 받는 정의는 두지 않는다
- **검증 시점**: 계약 위반은 가능한 한 빌드(APT)에서 드러나야 하고, APT를 거치지 않은 경우 런타임 등록 시 같은 규칙으로 검사한다

---

## 2. 현재 확정된 설계 결정

### 2.1 Konfig.Configuration 어노테이션

- `io.github.emuggie.konfig.Konfig.Configuration` — `@interface`
- `@Retention(RUNTIME)`, `@Target({TYPE, METHOD})`
- 어노테이션 속성에는 템플릿 경로를 두지 않는다 — 모든 설정은 메서드가 반환하는 `Konfig.ValueObject` 객체에 담긴다
- `basePackage`: 생성 record의 패키지. 기본값 `""`는 미지정을 뜻한다(어노테이션 속성은 `null`을 기본값으로 둘 수 없다)
  - 우선순위: 메서드 어노테이션의 `basePackage` → 클래스 어노테이션의 `basePackage` → Spec 패키지의 하위 `konfig` 패키지(기본 패키지 Spec은 `konfig`)
  - 생성 접근자는 클래스 어노테이션의 `basePackage`를 따른다. 접근자는 Spec 클래스마다 하나라서 메서드별 `basePackage`는 생성 record에만 적용된다(2.4)
  - 결정: `ValueObject.Builder.targetPackage(...)`는 제거했다. 생성 클래스 위치는 Spec 선언의 관심사이고, 설정 정의(ValueObject)에 둘 이유가 없다
- 클래스에 `@Konfig.Configuration`이 있으면 `Konfig.ValueObject`를 반환하는 모든 무인자 메서드를 대상으로 함
- 메서드에 개별 `@Konfig.Configuration`이 있으면 그것만 대상으로 함
- 어노테이션은 필수다. 런타임 `register`/`valueObject`도 어노테이션이 없는 클래스는 거부한다
- ValueObject에는 이름이 없다. Spec 클래스와 메서드 이름이 식별자이며, 생성 접근자가 이를 클래스 참조로 고정한다

### 2.2 타깃 클래스 결정 규칙 (KonfigSpecs)

별도 모드 값 없이 **선언 타입(declared type)** 유무 하나로 결정한다. `KonfigSpecs.Entry`는 `declaredType`(없으면 `null`)과 `targetClassName`만 가진다.

**선언 타입이 있는 경우 (사용자 타입)**:
- `Konfig.ValueObject<MyConfig>`처럼 구체적인 사용자 클래스가 제네릭에 명시된 경우
- 또는 `Konfig.ValueObject.builder(MyConfig.class)`로 클래스 토큰을 직접 전달한 경우
- 대상: 사용자가 직접 작성한 클래스 (Spec 컴파일 시점에 존재해야 함)
- 동작: 템플릿과 호환성 검사(APT, 런타임 등록 시) 후 바인딩. 클래스는 생성하지 않는다

**선언 타입이 없는 경우 (생성 타입)**:
- Raw `Konfig.ValueObject`, `Konfig.ValueObject<?>`, `Konfig.ValueObject<Object>`, `Konfig.ValueObject<Map<...>>` 인 경우
- 대상: APT가 템플릿으로 생성하는 record (Spec 컴파일 시 아직 없어도 됨). Map 반환 선언은 생성 record를 내부 모델로 사용해 `Map<String, Object>`로 변환한다
- 동작: `basePackage`(2.1) + `className` 조합의 `targetClassName`을 조회 후 바인딩한다. 등록 시 이 이름을 ValueObject 내부에 보관해 Map 반환 선언에서 생성 record를 찾는다
- 생성 record는 템플릿에서 만들어지므로 호환성 검사를 하지 않는다. 필드명은 템플릿 키를 Java 식별자로 변환한 것이라(`service-name` → `serviceName`) 현재 검사 규칙을 적용하면 오히려 실패한다

구분이 필요한 이유는 "타입의 소유자"가 다르기 때문이다. 사용자 타입은 검증 대상이고, 생성 타입은 생성 대상이다.

### 2.3 클래스 이름 기본값 규칙

- `Konfig.ValueObject.Builder.className(...)` 명시 시 해당 이름 사용
- 생략 시 메서드 이름을 PascalCase 변환 (예: `appConfig()` → `AppConfig`)

### 2.4 Konfig 메인 클래스와 생성 접근자

- 결정: 런타임 진입점은 APT가 생성한 접근자다. 문자열 이름 조회(`load(name)`, `of(name)`)와 패키지 스캔은 두지 않는다
  - 이유: "어떤 Spec이 있는가"를 빌드(소스 set)와 런타임(스캔 패키지·이름 문자열)이 따로 알면 둘을 사람이 맞춰야 하고, 실수는 런타임에야 드러난다. 접근자는 Spec을 클래스 참조로 가리키므로 불일치가 컴파일 오류가 된다
- 공개 API:
  - `Konfig.valueObject(Class<?> spec, String method, Class<T> type, ValueObject<?> configured, boolean checkCompatibility)`: 생성 접근자가 Spec 메서드를 직접 호출한 결과와 함께 호출한다. 최초 등록 시 검증하고 등록된 타입 지정 `ValueObject<T>`를 반환한다. 메서드가 없거나 타깃 타입이 다르면 예외
  - `Konfig.valueObject(Class<?> spec, String method, Class<T> type)`: 수동 접근용이다. reflection으로 Spec을 찾아 호출하고 등록한다
  - `Konfig.register(Class<?>... specs)`: 기동 시 일괄 검증이 필요할 때 사용한다. 플러그인 없이 쓸 때도 이 두 API를 직접 호출한다
- 레지스트리는 프로세스 전역 하나이며 Spec 클래스 → 메서드 이름 → 등록 정보로 보관한다. 같은 Spec의 재등록은 무시한다
- 같은 타깃 타입을 여러 메서드가 써도 된다(이름 기반 조회가 없으므로 모호성이 없다)
- 등록 실패(타깃 클래스 없음, 템플릿 불일치)는 해당 Spec만 등록되지 않게 하고 예외를 던진다
- 반환된 ValueObject는 불변이다. `.file(...)`, `.resource(...)`, `.env()`는 새 복사본을 만들고 `.build()`에서 객체 생성 및 Bean Validation을 수행한다. 템플릿 호환성은 등록 시 검증했으므로 다시 검사하지 않는다

```java
AppConfig config = com.example.konfig.AppSpec.appConfig().build();
AppConfig overridden = com.example.konfig.AppSpec.appConfig().file("config/override.yaml").env().build();
```

생성 접근자 규칙:
- 클래스 어노테이션의 `basePackage`(없으면 Spec의 하위 `konfig` 패키지)에 Spec과 같은 이름의 접근자 클래스를 생성한다(`com.example.AppSpec` → `com.example.konfig.AppSpec`). 중첩 클래스는 바깥 클래스 이름을 이어 붙인다(`Outer.InnerSpec` → `OuterInnerSpec`)
- 인스턴스 Spec 메서드가 있으면 접근자에 `private static final Spec SPEC = new Spec()`를 생성한다. 접근자는 reflection 대신 `SPEC.method()`를 직접 호출해 IDE 참조 추적과 컴파일 타임 시그니처 검사를 지원한다
- Spec 메서드마다 같은 이름의 `public static Konfig.ValueObject<T>` 메서드를 생성한다. `T`는 선언 타입 또는 생성 record
- `java.lang.Object` 메서드와 이름이 겹치는 Spec 메서드(`toString` 등)는 빌드 오류
- 접근자 이름이 생성 record 이름과 겹치면 빌드 오류

### 2.5 APT 프로세서 위치 및 역할

- `:runtime` 모듈에 포함 (Lombok 방식 — 단일 JAR)
- 사용자 Gradle 설정:
  ```kotlin
  plugins {
      id("io.github.emuggie.konfig")
  }

  dependencies {
      implementation("io.github.emuggie:konfig-runtime:x.x.x")
  }
  ```
  플러그인이 runtime을 `annotationProcessor`에 추가한다. `src/konfig/java`와 main source tree에서 발견한 Spec을 main 컴파일 전에 컴파일하며, main source tree의 다른 타입을 Spec이 참조할 수 있도록 sourcepath를 설정한다. konfig 출력은 main의 compile/runtime classpath에 포함된다. 출력(클래스와 템플릿)은 `compileJava`의 입력으로 선언되어 템플릿만 바뀌어도 record가 다시 생성된다
- APT 프로세서 동작:
  1. 컴파일된 konfig 출력에서 `@Konfig.Configuration` 클래스 탐색
  2. Spec 클래스 인스턴스화 → 메서드 호출 → `Konfig.ValueObject` 객체 수집
  3. 모든 `ValueObject`에 템플릿 경로가 하나 이상 있는지 확인하고, 없으면 컴파일 오류
  4. `Konfig.ValueObject.templatePaths()`를 Spec classloader에서 읽어 템플릿 파싱
  5. `TemplateSchemaParser` 로 스키마 추출
  6. 선언 타입은 호환성 검사, 선언 타입이 없으면 Java `record` 소스 파일 생성 (`Filer.createSourceFile()`)
  7. Spec마다 타입 지정 접근자 클래스 생성
- APT는 런타임 등록 정보(카탈로그)를 만들지 않는다. 빌드 시 Spec 탐색은 konfig source set 출력 디렉터리를 직접 순회한다
- source 적용 규칙(결정): source는 추가한 순서대로 적용하고 값은 뒤 source가 덮어쓴다. 단 컬렉션(배열, `List`) 값은 하나의 source에서만 받는다. 앞 source가 채운 컬렉션을 다른 source가 다시 채우면 오류다. 컬렉션을 병합할지 교체할지 모호하기 때문에 충돌로 본다

### 2.6 템플릿 파싱 및 타입 규칙

- 지원 포맷: YAML, JSON, TOML, Properties, XML, `.env`
- `.env`는 한 줄에 `KEY=value`를 사용하고, `#` 주석과 따옴표로 감싼 값을 허용한다
- `.env` 템플릿에는 prefix 없는 환경변수 이름을 선언한다. prefix는 배포 환경의 관심사라 `env.prefix(...)`로 런타임에만 붙인다
- `.env` 키를 속성 경로로 바꾸는 것(`SystemEnvNameConverter.toPropertyName`)은 생성 record에서 다른 포맷 템플릿의 객체와 합칠 때만 쓴다
- `.env` 템플릿의 변수 치환은 지원하지 않는다
- 초기 타입 키워드: `"DateTime"` → `DATE_TIME`, `"Date"` → `DATE`, `"Time"` → `TIME`, `"Instant"` → `INSTANT`
- YAML/JSON 리터럴: 입력 타입 그대로 (`Boolean`, `Integer`, `Long`, `Double`, `String`)
- Properties/XML/`.env`: 타입 키워드 우선, 아니면 숫자/불리언 추론, 아니면 `String`
- int 범위 안의 `Long` 값은 `INT`로 본다(TOML 정수는 항상 `Long`으로 읽힌다)
- **null**(결정): 템플릿의 `null`은 타입 미정(UNKNOWN)이다. 선언 모델은 필드 타입을 따르고, 생성 record는 `String`으로 만든다. 빈 배열 원소도 같다
- **Map 속성**(결정): `Map<String, V>` 필드에 대응하는 템플릿 객체의 하위 키는 값 타입 예시로 쓴다(초기값으로도 적용된다, 1.4). source의 Map 엔트리 키는 템플릿에 없어도 되고, 값은 첫 번째 예시의 타입·포맷으로 검증한다
  - 이유: Map 키는 YAML/JSON 등에서 동적으로 늘어나는 경우가 많아, 엔트리 키까지 계약으로 묶으면 너무 빡빡하다. 1.4 원칙의 예외로 Map 필드에만 적용한다
  - Map 여부는 클래스에서 알 수 있으므로 검증은 타깃 클래스의 Map 필드 경로를 받아 수행한다. 생성 record는 Map을 만들지 않는다
  - Map 키는 `String`, 값 타입은 구체 타입이어야 한다. 엔트리는 source 간에 병합되고 같은 키는 뒤 source가 덮어쓴다
- **생성 타입 이름 충돌**(결정): 생성 record 안의 중첩 타입 이름이 겹치면(최상위 타입 이름 포함) 번호를 붙이지 않고 빌드 오류를 낸다. 사용자가 템플릿 키나 `className`으로 해결한다

### 2.7 호환성 검사 정책

- 템플릿에 정의된 키가 Java 클래스에 없으면 오류. 필드 키 어노테이션(2.8)이 있는 필드는 어노테이션의 키로, 없는 필드는 필드 이름으로 대응한다
- Java 클래스에만 있는 추가 필드는 허용 (env 전용 필드 등)
- 선언 타입이 있는 경우에만 런타임 호환성 검사 실행
- 런타임에는 등록 시점에 한 번 검사하고, 이후 조회에서는 반복하지 않는다
- APT 단계에서도 동일 검사 수행 (빌드 타임 조기 발견). APT를 거치지 않은 Spec(main 또는 외부 JAR에 둔 Spec)은 런타임 등록 시 검사로 보완한다
- APT 단계에서는 선언 타입 유무와 관계없이 템플릿이 필수이며, 누락 시 오류

### 2.8 필드 키 어노테이션

사용자 타입의 필드에 source 포맷과 키를 직접 지정한다. 지정한 키는 해당 포맷 템플릿에 존재하는지 검증하고(1.4), 런타임에 값을 읽을 때 그대로 사용한다.

템플릿:

```json
{ "server": { "host": "localhost", "listen": { "port": 8080 } }, "admin": { "port": 9090 } }
```

```yaml
legacy:
  port: 8000
```

```dotenv
DB_URL=jdbc:postgresql://localhost/app
```

타입:

```java
record AppConfig(
        Server server,
        @Konfig.Yaml(name = "legacy.port") int legacyPort,
        @Konfig.SystemEnv(name = "DB_URL") String dbUrl,
        @Konfig.SystemEnv(name = "DB_URL") String primaryUrl) {
}

record Server(
        String host,
        @Konfig.Json(name = "listen.port") int port,
        @Konfig.Json(name = "admin.port", relative = false) int adminPort,
        @Konfig.Json(name = "admin.port", relative = false) int healthPort) {
}
```

- `Server.host`: 어노테이션이 없으므로 `server.host`는 전체 템플릿 중 한 곳(JSON)에만 선언되어야 한다(1.3). 객체 키 `server`는 하위 키가 겹치지 않으면 여러 템플릿에 나뉘어 있어도 된다
- `Server.port`: 상대 경로 `server.listen.port`
- `Server.adminPort`, `Server.healthPort`: 루트 기준 `admin.port`. 같은 키에 여러 필드를 묶는 예
- `dbUrl`, `primaryUrl`: `.env` 템플릿의 `DB_URL`을 exact로 읽는다
- 잘못된 예: YAML 템플릿에도 `server.host`를 선언하면 어노테이션 없는 `Server.host`의 키가 두 템플릿에 선언되므로 오류다

- 어노테이션 종류: `@Konfig.Json`, `@Konfig.Yaml`, `@Konfig.Toml`, `@Konfig.Xml`, `@Konfig.Properties`, `@Konfig.SystemEnv`. `Konfig`에 중첩 선언한다
  - 포맷별로 나누는 이유: 키를 어느 포맷으로 제공하기로 했는지를 코드에 명시해, 다른 포맷 source에 쓰는 사용자 실수를 잡아낸다(1.4)
- 선언: `@Retention(RUNTIME)`, `@Target({FIELD, RECORD_COMPONENT})`
- 속성(결정):
  - 구조화 포맷: `name`(기본 `""`), `relative`(기본 `true`), `converter`(기본 `<포맷>DefaultConverter`), `deserializer`(기본 `<포맷>DefaultDeserializer`)
  - `SystemEnv`: `name`, `converter`(기본 `SystemEnvDefaultConverter`), `deserializer`(기본 `SystemEnvDefaultDeserializer`). 환경변수는 평평하므로 `relative`는 없다
  - 바인딩 모델: 어노테이션이 없는 필드도 "템플릿이 정한 포맷의 기본 어노테이션"이 붙은 것으로 본다. 즉 기본 converter(ValueObject의 포맷별 converter)와 기본 deserializer를 쓴다. 어노테이션은 이 기본값 중 필요한 것만 바꾼다
- 키 결정 순서(결정): `name` → 어노테이션 `converter` → ValueObject 포맷별 converter
  - `name`이 있으면 그대로 쓴다. 없으면 어노테이션 converter가 기본 표시 클래스(`<포맷>DefaultConverter`)가 아닐 때 그 converter의 `toPropertyKey`로 필드 이름에서 키를 만든다. 그 외에는 ValueObject의 포맷별 converter로 만든다
  - `name`을 먼저 보는 이유: converter를 먼저 보면 기본 converter 여부와 name 유무의 조합으로 분기가 복잡해진다
  - `SystemEnv`에서 `name`이 없으면 부모 경로와 필드 이름을 env delimiter로 이은 뒤 env converter로 이름을 만든다. `env.prefix(...)`는 적용하지 않는다
- deserializer(결정): 포맷별 인터페이스를 구현하고, 각 포맷의 원본 노드를 받는다. 대상 타입은 구현 클래스의 제네릭 `T`로 정한다

  | 포맷 | 인터페이스 | 받는 값 |
  |---|---|---|
  | JSON | `JsonDeserializer<T>` | Jackson `JsonNode` |
  | YAML | `YamlDeserializer<T>` | SnakeYAML이 읽은 Java 값(Map/List/스칼라) |
  | TOML | `TomlDeserializer<T>` | tomlj 값(`TomlTable`/`TomlArray`/스칼라) |
  | XML | `XmlDeserializer<T>` | 키에 해당하는 `Element`. 같은 이름 형제가 여럿이면 부모 `Element` |
  | Properties | `PropertiesDeserializer<T>` | 정확히 일치하는 키는 `String`, 하위 키만 있으면 그 키들로 만든 Map/List |
  | SystemEnv | `SystemEnvDeserializer<T>` | `String` |

  - 원본 노드를 감싸지 않고 넘긴다. 감싸면 포맷 고유 정보를 다루기 어렵다. 이 때문에 Jackson과 tomlj는 runtime의 `api` 의존성이다
  - 기본 deserializer는 원본 노드를 범용 Java 값으로 바꾸고, 엔진이 필드 타입으로 변환한다. 사용자 deserializer의 결과는 변환하지 않고 그대로 넣는다
  - 사용자 deserializer가 있는 필드는 객체 타입이어도 값 필드로 취급한다. 템플릿 키가 객체여도 된다. 템플릿 타입 대신 deserializer의 `T`와 필드 타입의 호환성을 검사한다
  - 템플릿 초기값(1.4)도 같은 deserializer를 거친다
  - converter와 deserializer는 `INSTANCE` 정적 필드나 인자 없는 생성자로 만든다
- **한 필드에는 하나만 붙인다**(1 source - 1 result). 두 개 이상이면 APT와 런타임 등록 시 오류
- **같은 키에 여러 필드를 묶는 것은 허용한다**. 물리 키 하나를 여러 논리 필드로 옮기는 것은 흔한 사용 방식이다
- 어노테이션이 없는 필드의 키는 전체 템플릿 중 한 곳에만 선언되어야 한다(1.3)
- `name` 해석:
  - 구조화 포맷(JSON, YAML, TOML, XML, Properties): 템플릿 내 키 경로(예: `server.port`)
    - `relative = true`(기본): 필드를 담은 객체의 경로 기준 상대 경로. 최상위 타입에서는 루트 기준과 같다
    - `relative = false`: 템플릿 루트 기준 절대 경로. 깊은 물리 키를 다른 위치의 논리 필드로 옮길 때 쓴다
    - 키에 `.`이 들어간 경우: 기준 객체에서 남은 경로 전체(`.` 포함)를 하나의 키로 먼저 찾는다. 없으면 첫 `.` 앞 세그먼트로 한 단계 내려가 나머지 경로에 같은 규칙을 반복한다. 따라서 이스케이프 문법은 두지 않는다
  - `SystemEnv`: 환경변수 이름 그대로(exact). `env.prefix(...)`는 적용하지 않는다. prefix는 전역 규칙이고, 특정 환경변수를 지정하는 것은 exact여야 직관적이다
  - `name`은 converter를 거치지 않는다
- 검증:
  - 구조화 포맷: `name` 경로가 같은 포맷의 템플릿에 선언되어 있어야 한다. 다른 포맷 템플릿에만 있으면 오류
  - `SystemEnv`: 환경변수 템플릿(`.env`)에 같은 이름이 exact로 선언되어 있어야 한다. 환경변수라도 템플릿은 필수다(1.4). 현재 `.env` 파서는 키를 속성 경로로 변환하므로, 원래 변수 이름을 함께 보관해야 한다
  - 필수 여부와 무관하게 모든 어노테이션 키를 검증한다
  - 상위 객체 키의 존재 여부는 검사하지 않는다. 사용자 타입의 객체 필드 아래 필드가 `relative = false`로 다른 경로를 가리키면, 그 객체 필드의 키는 템플릿에 없어도 된다. 검사 대상은 어노테이션 키(해당 포맷 템플릿에 있는지)와 템플릿 키(대응 필드가 있는지)뿐이다
  - APT(선언 타입 호환성 검사)와 런타임 등록 시 같은 규칙으로 검사한다
- 값 로드: 어노테이션 필드는 지정 포맷의 source에서 지정 키로만 값을 받는다
- 구현 세부:
  - **키 대조 방향(결정, B)**: 모든 필드는 "필드 경로 → 템플릿 키" 방향으로 키를 한 번 계산하고, 템플릿·source에서 그 원래 키를 그대로 찾는다. 키를 속성 이름으로 바꿔 대조하지 않는다
    - 이유: 템플릿에 적힌 철자가 곧 키라 계약(1.4)과 맞고, 여러 철자가 한 이름으로 모이는 모호함이 없다. 템플릿 검사, 값 검증, 원본 노드 탐색, 초기값 적용이 같은 키 공간을 쓴다
    - 결과: `PropertyNameConverter`는 `toPropertyKey`(속성 이름 → 키)만 가진다. `CamelCase` converter는 `serviceName` → `service-name` 한 가지 철자만 인정한다
    - 어노테이션이 없는 필드는 포맷마다 후보 키(구조화 포맷은 ValueObject converter, 환경변수는 env converter)를 계산하고, 그 키를 선언한 템플릿의 포맷에 묶인다
  - 스키마(`TemplateSchema`): 포맷별 원래 키 트리(`formatRoots`), `.env` 변수(`environmentVariables`), 포맷별 값 키 선언 위치(`declarations`), 생성 record용 병합 트리(`root`)와 각 값 키의 출처(`origins`), 중복 키(`duplicateKeys`)
  - 호환성 검사: 필드 쪽에서 계산한 키가 템플릿에 있는지와 타입을 보고, 템플릿의 모든 값 키가 어떤 필드에 묶였는지(Map·사용자 deserializer 필드는 하위 키 전체 포함)를 확인한다
  - 값 검증은 source 포맷 템플릿의 원래 키 트리로 한다. 다른 포맷 템플릿에만 있는 키면 그 포맷을 알려 준다
  - XML에서 같은 이름 형제 요소가 반복되면(감싸는 요소 없는 리스트) 기본 deserializer는 각 요소를 리스트로 만들고, 사용자 `XmlDeserializer`에는 부모 요소를 넘긴다
  - 객체 필드에 붙인 어노테이션과 컬렉션 원소 타입 안의 어노테이션은 오류다(4.8-2)
  - `@Konfig.Properties` 컬렉션 필드는 `key.0`, `key.0.name` 같은 인덱스 키도 받는다
  - 어노테이션 `Konfig.Properties`가 `Konfig` 안에서 `java.util.Properties`를 가리므로 `Konfig` 내부 코드는 `java.util.Properties`를 전체 이름으로 쓴다
- 객체 생성: 객체 필드의 키가 source에 없어도 하위 필드 중 하나라도 값을 받으면 그 객체를 생성한다
- 같은 부모 아래 키를 여러 포맷으로 나누는 경우(예: `server.host`는 JSON, `server.password`는 YAML)는 어노테이션 없이도 된다. 객체 키는 템플릿 간에 병합되고(1.3), 각 값 키는 선언된 템플릿의 포맷으로만 받는다

---

## 3. 미구현 항목 및 작업 순서

### 3.1 Runtime 확정 작업

완료:

1. **`Konfig.Configuration` 어노테이션**: 메인 진입점에 중첩 선언
2. **`Konfig` 메인 클래스**: 정적 `register()`, `valueObject()` 외부 API
3. **`ValueObject.name()`**: 제거 — Spec 클래스와 메서드가 식별자
4. **`KonfigSpecs` 내부화**: 외부 공개 API를 `Konfig`으로 통합
5. **런타임 레지스트리**: Spec을 처음 쓸 때(또는 `register` 시) 등록하고 이후 재사용

### 3.2 APT 프로세서 구현 (Phase 2 — runtime 모듈 내)

완료:

- `javax.annotation.processing.AbstractProcessor` 상속
- `src/konfig/java`와 main source tree에서 발견한 Spec을 먼저 컴파일하고, main 컴파일에서 처리기가 해당 출력 디렉터리의 Spec을 실행
- `Konfig.ValueObject`의 템플릿 스키마로 Java record 생성, 선언 타입은 빌드 시 호환성 검사
- `META-INF/services/javax.annotation.processing.Processor` 등록
- Spec의 선행 컴파일 산출물을 처리하므로 처리기는 annotation round가 비어 있어도 호출되도록 `"*"` 타입을 지원

### 3.3 런타임 Spec 탐색

- 결정: APT 카탈로그와 패키지 스캔을 모두 두지 않는다. 런타임은 생성 접근자 또는 `register`로 전달된 클래스 참조로만 Spec을 안다(2.4)

---

## 4. 추후 결정이 필요한 미결 사항 (Open Questions)

### 4.1 템플릿 문법 세부 규칙

1. 타입 키워드 이스케이프 규칙 (`"DateTime"` 이 실제 기본값으로 쓰여야 하는 경우)
2. `required` / Validation 제약 표기 방법 (키 suffix `?`/`!`, 별도 메타 블록 등)
3. 빈 배열(`[]`) 원소 타입 처리
4. XML 단수/복수 태그 변환 규칙

### 4.2 APT 실행 시 Spec 클래스 로딩 방법

- **결정 및 구현 완료**: Gradle은 `src/konfig/java`와 main source tree의 Spec을 먼저 컴파일한다. Maven은 기본 `src/konfig/java` 경로를 사용하며 source/resource 디렉터리를 설정으로 바꿀 수 있다
- Gradle 플러그인이 konfig 출력을 main 컴파일의 입력·classpath로 설정하고, Spec 출력 디렉터리와 런타임 classpath를 annotation processor 옵션으로 전달한다
- Spec 출력은 애플리케이션 classpath와 라이브러리 JAR에 포함되어 생성 접근자가 참조한다
- Spec에서 사용자 타입을 선언하는 경우 해당 타입을 sourcepath 또는 컴파일 classpath에서 사용할 수 있어야 한다

### 4.3 호환성 검사 Strict 모드

- 현재: 단방향 (템플릿 → 클래스)
- 양방향 1:1 검사 옵션이 필요한지 확인 필요

### 4.4 :plugins:gradle 모듈 (Phase 3)

- **구현 완료 범위**: `io.github.emuggie.konfig` 플러그인이 `konfig` source set 및 main Spec 선행 컴파일과 코드 생성 순서를 설정
- 미구현: 별도 `checkKonfig` 태스크와 `generateKonfig` 태스크 분리 여부 및 역할 분담

### 4.5 런타임 레지스트리 후속 결정

1. **결정**: 로드 결과는 캐싱하지 않는다. 레지스트리는 설정 정의(ValueObject)만 재사용하고, `build()`는 호출마다 소스에서 다시 읽는다. 로드한 인스턴스의 캐싱은 사용자가 결정한다
2. 검증 시점: 접근자 방식은 Spec을 처음 쓸 때 검증한다. 기동 시 전체 검증을 강제할 수단(예: 생성 클래스에 전체 Spec 목록 제공)이 필요한지 결정 필요
3. 예외 모델: 접근자와 `build()`가 `IOException`, `ReflectiveOperationException` 검사 예외를 던진다. 전용 비검사 예외로 감쌀지 결정 필요
4. 생성 타입의 런타임 호환성 검사: 생성 record 필드명 변환 규칙과 검사 규칙이 달라 검사하지 않는다(2.2). 외부에서 같은 이름의 클래스를 넣은 경우까지 막을지 결정 필요
5. 레지스트리 초기화 API(`clear` 등) 공개 여부: 현재 테스트용 package-private 메서드만 있다

### 4.6 배포 좌표 정합성

- 잠정 결정: 배포 좌표는 `io.github.emuggie:konfig-runtime`, `io.github.emuggie:konfig-maven-plugin`이다. Gradle·Maven 플러그인이 모두 이 runtime 좌표를 processor로 추가하므로 `maven-publish` publication에 이 좌표를 지정했다
- Gradle 프로젝트 자체의 group(`io.github.emuggie.konfig`)과 모듈 이름(`runtime`)은 publication 좌표와 다르다. 맞출지, 원격 저장소(Maven Central 등)와 Gradle Plugin Portal 배포 설정을 언제 추가할지 결정 필요

### 4.7 Maven 플러그인

- 결정: Maven에는 source set이 없으므로 `<extensions>true</extensions>` 플러그인으로 Gradle 플러그인과 같은 계약을 맞춘다
  - `KonfigLifecycleParticipant`(afterProjectsRead): `prepare` 실행을 추가하고, `default-compile` execution에만 `-Akonfig.specs.output`, `-Akonfig.specs.classpath`(project property 참조), `annotationProcessorPaths`의 `konfig-runtime`, `proc=full`을 추가한다. test 컴파일에는 넣지 않아 record가 중복 생성되지 않는다
  - `konfig:prepare`(process-resources): Spec을 in-process javac로 `target/konfig-classes`에 컴파일하고 템플릿을 복사한 뒤 `target/classes`에도 복사한다. Maven compiler에는 compile classpath에 디렉터리를 추가하는 설정이 없어서, 출력 디렉터리에 복사해 classpath와 JAR 포함을 해결한다. processor는 `target/konfig-classes`만 순회하므로 다른 main 클래스를 Spec으로 오인하지 않는다
  - 증분: Spec 소스, 템플릿, classpath, 컴파일 설정의 해시가 같으면 Spec 컴파일을 건너뛴다. 다르면 `target/maven-status/maven-compiler-plugin/compile`을 지워 main 컴파일을 다시 하게 한다. 이전에 복사한 파일 목록을 기록해 삭제된 Spec의 출력을 정리한다
  - runtime의 jackson, snakeyaml 등은 pom에서 runtime scope라 compile classpath에서 processor를 찾으면 로드되지 않는다. 그래서 `annotationProcessorPaths`로 runtime 의존성까지 해결한다. 이 때문에 classpath 기반 processor 탐색이 꺼지므로 다른 processor는 사용자가 명시해야 한다
- plugin.xml과 Sisu 인덱스는 maven-plugin-plugin 없이 직접 작성한다. mojo가 하나뿐이라 도구 의존성을 늘리지 않았다
- 검증: 실제 Maven 3.9.9로 샘플 프로젝트를 빌드·실행해 확인했다(생성 record, 접근자, main의 사용자 타입 참조, 템플릿만 변경 시 재생성, 무변경 시 생략, test 컴파일 무영향). 저장소의 자동 테스트는 participant 설정 변경만 다룬다
- 미결: Maven 통합 테스트를 저장소에 둘지(maven-invoker-plugin 대체 수단 필요), maven-plugin-plugin으로 descriptor를 생성할지, 멀티 모듈 reactor에서 라이브러리 모듈 Spec을 참조하는 구성의 검증

### 4.8 필드 키 어노테이션 후속 (2.8)

1. **Reminder — 필수 여부 판단**: 템플릿은 모든 키를 담고 필수 여부와 무관하게 검증한다. 키가 필수인지는 `.resource(...)`/`.file(...)` 등 실제 값 source를 지정하는 시점에 판단하도록 설계해야 한다. 표기 방법은 4.1-2와 함께 결정
2. 경로 표기 세부: 상대/절대(`relative`, 기본 `true`)와 `.` 포함 키 탐색 규칙은 결정했다(2.8). 배열 원소 경로 표기(인덱스 지정, 컬렉션 원소 타입 안의 어노테이션 기준 경로)는 미결
3. **결정·구현**: 생성 record의 값 컴포넌트에 원래 템플릿 키 어노테이션을 붙인다(`@Konfig.Yaml(name = "service-name", relative = false)`, `.env`는 `@Konfig.SystemEnv(name = "...")`). 컬렉션 원소 record는 상대 이름을 붙인다. 생성 타입에 호환성 검사를 적용할지는 4.5-4에서 결정
4. **결정·구현**: 어노테이션이 없는 필드의 키는 전체 템플릿 중 한 곳에만 선언되어야 하고, 그 템플릿의 포맷 source로만 값을 받는다(1.3). 템플릿 파일만 보고 값의 출처를 알 수 있어야 한다

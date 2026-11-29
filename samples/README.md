# Konfig 샘플

샘플은 사용 방식에 따라 세 프로젝트로 나뉩니다. 모든 샘플은 `./gradlew publishToMavenLocal`로 저장소 루트의 runtime을 로컬 저장소에 게시한 뒤 실행합니다.

| 프로젝트 | 플러그인 | 케이스 |
| --- | --- | --- |
| [`gradle`](gradle) | 사용(Gradle) | 타입 지정(`declared`), 자동 생성(`generated`) |
| [`maven`](maven) | 사용(Maven) | `gradle`과 같은 두 케이스 |
| [`gradle-without-plugin`](gradle-without-plugin) | 미사용 | 타입 지정, 런타임 검증 |

## 공통 규칙

- `src/main/resources/konfig/`: 템플릿. Java 타입 이름과 필수·선택·기본값을 적습니다. `int`는 필수, `int(8080)`은 기본값 8080, `String?`은 선택입니다.
- `src/main/resources/defaults/`: 템플릿 기본값으로 적을 수 없는 리스트·Map 기본값. 호출하는 쪽이 로더에 `resource(...)`로 가장 먼저 추가합니다.
- Spec(builder)은 템플릿과 locator 같은 계약만 정의하고 값 source는 넣지 않습니다. 값은 기본값 → 운영 파일 → 환경 변수 순으로 호출하는 쪽에서 추가합니다.
- `config/`: 운영 환경 값. 실행 시 `file(...)`로 읽어 기본값을 덮어씁니다.
- 환경 변수는 `.env` 템플릿에 선언한 이름만 읽습니다. 실행 작업이 예시 값을 넣어 줍니다.
- source는 추가한 순서대로 적용되고, 뒤 source가 값을 덮어씁니다. 리스트와 Map도 통째로 교체됩니다.

## 케이스 1. 타입 지정 + 플러그인 (`gradle`, `maven`의 `org.example.declared`)

직접 정의한 `AppConfig` record에 값을 읽습니다. 플러그인은 빌드할 때 템플릿과 `AppConfig`가 맞는지 검증하고, 접근자 `org.example.declared.konfig.AppSpec`을 생성합니다.

| 설정 | 포맷 | 템플릿 키 | 보여 주는 기능 |
| --- | --- | --- | --- |
| 서버 host·port·최대 연결 수·리전 | YAML | `server.host`, `server.port`, `server.max-connections`, `server.region` | `KebabCaseLocator`로 `maxConnections` → `max-connections`, 템플릿 기본값(`int(8080)`), 선택 값(`String?`) |
| 워커 병렬도·큐 크기 | TOML | `worker.parallelism`, `worker.queue-capacity` | 포맷별 locator 설정 |
| 데이터베이스 호스트·포트·이름 | JSON | `database` (접속 URL 문자열) | 사용자 deserializer(`DatabaseUrlDeserializer`)로 문자열을 객체로 변환 |
| 데이터베이스 비밀번호 | `.env` | `DB_PASSWORD` | mixin: deserializer가 만든 `Database`에 하위 어노테이션(`@Konfig.SystemEnv`) 값을 덧씌움. 기본값 없는 필수 값 |
| 기능 플래그 목록 | XML | `features.feature[]` | 객체 리스트 |
| 초당 요청 제한 | Properties | `limits.requests-per-second` | 키 이름 직접 지정(`@Konfig.Properties(name = ...)`) |
| 정기 점검일 | YAML | `maintenance.date` (`2026/12/24`) | 날짜 deserializer 직접 구현(`SlashDateDeserializer`) |

```bash
./gradlew -p samples/gradle run
```

출력 예:

```
server      : Server[host=0.0.0.0, port=9090, maxConnections=500, region=null]
worker      : Worker[parallelism=16, queueCapacity=1000]
database    : Database[host=db.internal, port=5432, name=orders, password=from-environment]
features    : [Feature[name=search, enabled=true], Feature[name=recommendation, enabled=false]]
rate limit  : 100 req/s
maintenance : 2026-12-24
```

## 케이스 2. 자동 생성 + 플러그인 (`gradle`, `maven`의 `org.example.generated`)

타입을 만들지 않고 템플릿만으로 record를 생성합니다. Spec 메서드가 `KonfigLoader<?>`를 반환하면 `Batch` record가, `KonfigLoader<Map<String, Object>>`를 반환하면 같은 구조의 Map이 만들어집니다.

- 생성 record는 포맷별로 묶입니다: `batch.yaml().job().parallelism()`, `batch.json().quotas()`, `batch.env().batchApiToken()`
- 키는 Java 식별자로 바뀝니다(`max-attempts` → `maxAttempts`). 컴포넌트에는 원래 키가 어노테이션으로 기록됩니다.
- Map 반환은 키를 바꾸지 않습니다: `{yaml={job={retry={max-attempts=5, ...}}}, json={...}, env={BATCH_API_TOKEN=...}}`

| 설정 | 포맷 | 템플릿 키 |
| --- | --- | --- |
| 배치 작업 이름·일정·담당자·병렬도·재시도 | YAML | `job.name`, `job.schedule`, `job.owner`(선택), `job.parallelism`, `job.retry.max-attempts`, `job.retry.backoff-millis` |
| 저장소 버킷·리전, 파티션 목록, 파티션별 할당량 | JSON | `storage.*`, `partitions` (`["String"]`), `quotas` (`Map<String, Integer>`) |
| API 토큰 | `.env` | `BATCH_API_TOKEN` |

```bash
./gradlew -p samples/gradle runGenerated
```

## 케이스 3. 타입 지정 + 플러그인 미사용 (`gradle-without-plugin`)

플러그인 없이 runtime 의존성만 추가합니다. `@Konfig.Configuration`이나 생성 접근자 없이 `Konfig.builder(AppConfig.class)`로 바로 읽고, 템플릿 검증은 로드할 때 합니다. 템플릿에서 타입을 생성하거나 빌드 시점에 검증하려면 플러그인이 필요합니다.

- 케이스 1과 같은 서버·워커·데이터베이스(mixin)·점검일 설정을 builder 코드로 직접 구성합니다.
- 환경 변수 source 없이 읽어 필수 값(`DB_PASSWORD`) 누락 오류를 보여 줍니다.
- 템플릿과 맞지 않는 `MissingKeyConfig`를 일부러 읽어 런타임 검증 오류를 보여 줍니다(템플릿에 없는 필드, 필드에 묶이지 않은 템플릿 키).

```bash
./gradlew -p samples/gradle-without-plugin run
```

## Maven

`maven` 샘플은 `gradle` 샘플과 같은 코드와 리소스를 Maven 플러그인으로 빌드합니다. `specSourceDirectory`와 `specIncludes`로 main 소스의 Spec을 지정합니다.

`config/` 파일을 실행 디렉터리 기준으로 읽으므로 `samples/maven`에서 실행합니다.

```bash
cd samples/maven
DB_PASSWORD=from-environment mvn compile exec:java
BATCH_API_TOKEN=token mvn compile exec:java -Dexec.mainClass=org.example.generated.GeneratedMain
```

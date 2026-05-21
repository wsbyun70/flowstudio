# flowstudio-backend

설비 통신 비즈니스 로직 시각화 도구의 백엔드. Spring Boot 2.7 + Java 8 기반 그래프 인터프리터.

## Phase 1 산출물 (현재)

- 코어 인터페이스: `FlowNode`, `NodeContext`, `NodeSchema`, `Trigger`, `LogLevel`
- 엔진: `NodeRegistry` (자동 수집), `GraphRunner` (deploy/undeploy/fire), `GraphRepository` (JSON 파일 저장)
- DSL 모델: `GraphDef`, `GraphDef.NodeDef`, `GraphDef.EdgeDef`
- 노드 1개: `LogNode` (id=`util.log`)
- 테스트: `GraphRunnerTest` (등록 / deploy 자동 fire / 수동 fire / undeploy / 미등록 노드 타입)

## 빌드

Maven 3.6+ 와 JDK 1.8 필요.

```bash
mvn clean test            # 단위 테스트 실행
mvn spring-boot:run       # 8080 포트로 실행
```

Maven이 PATH에 없는 경우:
- **Eclipse 사용자**: `File → Import → Existing Maven Projects` 로 가져온 뒤 `Run As → Maven test` 실행
- **수동 설치**: https://maven.apache.org/download.cgi 에서 `apache-maven-3.9.x-bin.zip` 받아 압축 해제 + `bin` 폴더를 PATH에 추가

## 디렉토리 구조

```
flowstudio-backend/
└─ src/main/java/com/flowstudio/
   ├─ FlowstudioApplication.java
   ├─ node/                     # 인터페이스 + 노드 구현체
   │  ├─ FlowNode.java
   │  ├─ NodeContext.java
   │  ├─ NodeSchema.java
   │  ├─ Trigger.java
   │  ├─ LogLevel.java
   │  └─ LogNode.java          # @Component — 자동 수집 대상
   └─ engine/
      ├─ GraphDef.java          # DSL JSON 모델
      ├─ NodeRegistry.java      # @Autowired List<FlowNode>
      ├─ GraphRunner.java       # 인터프리터
      └─ GraphRepository.java   # 파일 저장
```

## 새 노드 추가 방법

1. `FlowNode` 구현 클래스 작성
2. `@Component` 어노테이션 부착
3. `getId()`는 전역 고유 (예: `"hsms.on-equipment-message"`, `"db.insert"`)
4. Spring 기동 시 `NodeRegistry`가 자동 수집. id 중복 시 즉시 `IllegalStateException`

## 다음 Phase

Phase 2 — HSMS / DB / HTTP 노드 추가 (TAS의 `HsmsServer.java` 등 복사 + 4개 노드 구현)

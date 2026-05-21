# FlowStudio — 진행 상황 및 다음 작업

> 본 문서는 프로젝트를 일시 중단했다가 **다시 컨텍스트를 회복할 때 가장 먼저 읽는 문서**.
> 마지막 갱신: 2026-05-21

## 한눈에 보기

| 단계 | 산출물 | 테스트 | 상태 |
|---|---|---|---|
| PoC Phase 1 — 인터프리터 골격 + LogNode | 6 인터페이스 + 3 엔진 + 1 노드 | 4 | ✅ |
| PoC Phase 2 — HSMS/DB/HTTP 노드 4개 | 노드 5개 (총합) | 20 | ✅ |
| PoC Phase 3 — REST + WebSocket 종단 | A안 시나리오 | 24 | ✅ |
| PoC Phase 4 — React 프론트엔드 | Canvas + Palette + PropertyPanel | (UI 시연) | ✅ |
| 마일스톤 1 — 시나리오 C (S2F41 RCMD) | 노드 7개 + ConnectionPool | 36 → 40 | ✅ |
| 마일스톤 2 — 정적 분석 + UX 강화 | GraphValidator + 8 규칙 | 49 | ✅ |
| 마일스톤 3 — 인증/권한 + 멀티 사용자 | Spring Security + RBAC + 소유권 | 63 | ✅ |

**현재 종합 검증**:
- 백엔드: `mvn clean test` → 63 통과
- 프론트엔드: `npm run build` → TypeScript + Vite 정상

## 다음 마일스톤 후보

PoC 계획서([hsms-log-misty-dove.md](../../../Users/ACETECH/.claude/plans/hsms-log-misty-dove.md))의 "PoC 이후 확장 경로"와 마일스톤 3 종료 시점 후보 표.

| 마일스톤 | 비용 (part-time) | 효용 | 비고 |
|---|---|---|---|
| 그래프 버전 관리 + Audit log | 2주 | 변경 이력, 롤백, 컴플라이언스 | 마일스톤 3 후속 권장 |
| Oracle DB + Docker + CI | 1~2주 | H2 → Oracle, 컨테이너화, CI/CD | 운영 출시 직전 |
| 운영 모니터링 + 메트릭 | 2주 | Actuator + Prometheus + Grafana | 알람, 헬스체크 |
| 사용자 관리 UI + CSRF + 세션 영구화 | 2주 | 인증 시스템 운영 수준 | 마일스톤 3 보강 |
| 시나리오 B (S1F1→S1F2) | 1주 | 양방향 검증 (현재 wbit=false 패턴으로 가능) | 노드 1개 추가 |
| 추가 SECS-II 데이터 인코딩 | 2주 | byte[] → SECS-II 구조 변환 노드 | 실 산업 적용 시 필수 |

**다시 시작 시 권장 순서**:
1. 그래프 버전 관리 + Audit (운영 컴플라이언스 보강)
2. Oracle DB + Docker + CI (운영 인프라 표준화)
3. 운영 모니터링 (알람, 헬스체크)
4. 사용자 관리 UI (관리자 화면 보강)

## 마일스톤별 상세 산출물

### 마일스톤 1 — 시나리오 C: S2F41 RCMD 송신

**핵심 컴포넌트**:
- `HsmsConnectionPool` (`@Component`) — graphId별 단일 ACTIVE 연결 + multi-listener dispatch
- `SendPrimaryNode` — HSMS data message 송신 + W-bit reply 동기 대기
- `OnHttpRequestNode` — 외부 HTTP POST 트리거 (com.sun.net.httpserver)

**검증**:
- `HsmsConnectionPoolTest` — same client / separate per graph / release / multi-listener
- `SendPrimaryNodeTest` — wbit=false / wbit=true round-trip / timeout / input.body override
- `ScenarioCTest` — 외부 HTTP → 그래프 → S2F41 → reply 종단

**핵심 설계**:
- 같은 그래프 안 여러 SendPrimary 노드가 한 connection 공유 (SELECT 교환 1회만)
- ConnectionPool이 multi-listener dispatch 책임 — SendPrimary가 임시 listener로 자체 systemBytes 응답만 매칭
- W-bit 송신 시 `BlockingQueue` + `CountDownLatch` 패턴으로 동기 대기

### 마일스톤 2 — 정적 분석 + UX 강화

**핵심 컴포넌트**:
- `GraphValidator` — 8개 검증 규칙 (cycle detection은 DFS 3-color)
- `ValidationIssue`, `ValidationResult` POJO (Jackson 직렬화)
- `PropertySpec.required` 필드 추가 (생성자 overload — 기존 코드 무영향)

**검증 규칙**:

| Code | Level | 검증 |
|---|---|---|
| `DUPLICATE_NODE_ID` | ERROR | 같은 노드 ID 2개 이상 |
| `UNKNOWN_NODE_TYPE` | ERROR | NodeRegistry에 미등록 type |
| `MISSING_REQUIRED_PROPERTY` | ERROR | required 속성이 비어있음 |
| `DANGLING_EDGE` | ERROR | edge가 존재하지 않는 노드 가리킴 |
| `CYCLE_DETECTED` | ERROR | 사이클 (무한 재귀 위험) |
| `UNCONNECTED_INPUT` | WARNING | 트리거 아닌 노드의 입력 미연결 |
| `UNCONNECTED_OUTPUT` | WARNING | 출력 포트가 어디로도 안 감 |
| `GRAPH_EMPTY` | WARNING | 노드 0개 |

**UX**:
- 클라이언트가 300ms debounce로 백엔드 `/api/graphs/validate` 호출 — **검증 로직 단일 진실 원천 (백엔드)**
- 오류 노드 빨간 테두리, 경고 노드 노란 테두리
- PropertyPanel: required 속성 라벨에 `*`, 비어있을 때 빨간 강조
- 헤더 배지: `✓ valid` 또는 `N errors / M warnings`
- Deploy 버튼 errors > 0일 때 `disabled`
- 서버 측에서도 PUT/deploy 시점에 재검증 — 클라이언트 우회 불가

### 마일스톤 3 — 인증/권한 + 멀티 사용자

**핵심 컴포넌트**:
- `SecurityConfig` — Spring Security 5.7 + BCrypt + Basic + session cookie + 401 entry
- `AuthController` — `/api/auth/login` (POST), `/api/auth/logout` (POST), `/api/auth/me` (GET)
- `UserRepository` + `FlowUser` + `CustomUserDetailsService` — JdbcTemplate 기반
- `DataSeeder` (`ApplicationRunner`) — admin/user 계정 자동 시드
- `GraphController` 권한 체크 — ADMIN 모두 / USER owner만 / owner=null 레거시는 모두 read

**권한 매트릭스**:

| | ADMIN의 그래프 | USER의 그래프 | 본인 그래프 | 다른 사람 owner로 PUT |
|---|---|---|---|---|
| ADMIN | ✅ | ✅ | ✅ | owner 강제 admin |
| USER | ❌ 403 | ✅ (본인일 때) | ✅ | owner 강제 user |
| 미인증 | ❌ 401 | ❌ 401 | ❌ 401 | ❌ 401 |

**프론트엔드**:
- 시작 시 `/api/auth/me` 호출 → 401이면 LoginScreen, 200이면 메인 UI
- `restClient.send()`에 `credentials: 'include'` — cookie 자동 전송
- 모든 호출의 catch에서 `ApiError && status === 401` 검출 시 자동 로그아웃
- 우상단에 사용자 이름 + 역할 배지 + Sign out 버튼

## 핵심 설계 결정 (Why 보존)

### 인터프리터 구조 — 동기 재귀

GraphRunner는 노드 emit 시 downstream을 동기 재귀로 호출. 단순하지만 사이클 시 무한 재귀 → 마일스톤 2의 `CYCLE_DETECTED` 검증으로 차단.

운영 단계 가능 변경: 노드 emit → 큐 enqueue → worker pool dequeue. 비동기로 전환 시 NodeExecutionEvent 순서 보장 필요.

### NodeRegistry — `@Autowired List<FlowNode>`

모든 `@Component FlowNode` 자동 수집 + id 중복 검사 `@PostConstruct` 시점에 fail-fast. 새 노드 추가 = `@Component` 한 줄.

### 그래프 직렬화 — JSON 파일

`flowstudio.graphs-dir` 디렉토리에 `<graphId>.json` 1개 파일. 테스트는 `${java.io.tmpdir}/flowstudio-test-graphs-*` 로 격리.

운영 단계 가능 변경: DB 영구 저장 + 버전 관리 (다음 마일스톤 후보).

### HSMS 코드 출처

TAS의 `HsmsServer.java`/`HsmsClient.java`/`HsmsMessage.java`를 `com.flowstudio.hsms` 패키지로 복사. 본질 변경 없음. 운영 단계에 라이브러리 추출하거나 그대로 유지.

### Spring Boot vs Dynamic Web Project

선택: Spring Boot 2.7 + embedded Tomcat. 이유:
- 빠른 프로토타이핑 (`java -jar` 한 줄)
- `@SpringBootTest` 통합 테스트 부담 작음
- 모던 Java 신규 프로젝트 표준 (인재 채용)
- Fat jar → Docker 한 줄

TAS는 Dynamic Web Project + 외부 Tomcat — 그 환경 제약(폐쇄망 lib/ 수동, 기존 Tomcat 재활용, IE11 호환) 때문이고, FlowStudio는 상용 출시 목표라 제약이 다름.

### Spring Security 인증 방식 — Session cookie + BCrypt

PoC 단순성 우선. JWT/LDAP는 향후 마일스톤. HTTP Basic도 활성 — 테스트와 REST 통합용.

CSRF는 PoC에서 disabled. 운영 단계엔 `CookieCsrfTokenRepository.withHttpOnlyFalse()` 활성 권장.

### 그래프 소유권 모델

`GraphDef.owner` 단일 필드. PUT 시 자동으로 현재 사용자 이름으로 override (USER가 다른 사람 owner로 위장 불가). 레거시 `owner=null`은 누구나 read.

향후 협업 필요 시 `collaborators` 리스트 + 역할(EDITOR/VIEWER) 추가.

## 알려진 한계 / 미구현

| 항목 | 영향 | 처리 방안 |
|---|---|---|
| CSRF disabled | XSS 결합 시 CSRF 가능 | 운영 단계에 CookieCsrfTokenRepository 활성 |
| 세션 메모리 저장 | 재시작 시 모든 로그인 무효 | Redis 세션 저장소 (운영 단계) |
| 사용자 관리 UI 없음 | 신규 사용자 SQL로 직접 추가 필요 | 관리자 화면 마일스톤 |
| Audit log 없음 | 변경 이력 추적 불가 | 별도 마일스톤 |
| 그래프 버전 관리 없음 | 롤백 불가 | 별도 마일스톤 |
| 비밀번호 변경 / 잊어버림 흐름 없음 | 운영 PoC라 OK | 운영 출시 직전 |
| 그래프 collaborator 공유 없음 | owner 1명만 | 협업 필요 시 |
| 운영 모니터링/메트릭 없음 | 알람/헬스체크 부재 | 운영 인프라 마일스톤 |
| H2 in-memory DB | 운영 부적합 | Oracle 전환 마일스톤 |
| WebSocket 인증은 session cookie에 의존 | OK (현재 구현 정상) | — |
| 노드 emit 동기 재귀 | 사이클 = 무한 재귀 (검증으로 차단) | 비동기 큐로 전환 (대규모 운영 시) |

## 한 번에 컨텍스트 회복하기 (체크리스트)

다시 작업 시작할 때:

1. [README.md](README.md) 읽고 빌드/실행 명령 확인
2. 본 문서로 "마지막 종료 상태"와 "다음 작업 후보" 파악
3. 백엔드 검증: `cd flowstudio-backend && mvn test` — 63 통과 확인
4. 프론트엔드 검증: `cd flowstudio-frontend && npm run build` — 통과 확인
5. 로컬 시연: 백엔드 `mvn spring-boot:run` + 프론트엔드 `npm run dev` → http://127.0.0.1:5173 → `admin/admin123` 로그인
6. 다음 마일스톤 선택 → 작업 시작

## 데모 계정 (보안 주의)

| 계정 | 비밀번호 | 권한 |
|---|---|---|
| admin | admin123 | ADMIN + USER |
| user | user123 | USER |

위 두 계정은 `DataSeeder`가 매 부팅 시 자동 생성. 운영 출시 전 반드시 변경. 또는 운영 환경에선 `DataSeeder` profile 분리 (`@Profile("!prod")`).

## 외부 의존성 라이센스 요약

| 의존성 | 라이센스 | 상업 안전 |
|---|---|---|
| Spring Boot 2.7 | Apache 2.0 | ✅ |
| Spring Security 5.7 | Apache 2.0 | ✅ |
| H2 Database | MPL 2.0 + EPL 1.0 | ✅ (runtime scope, PoC만) |
| Jackson | Apache 2.0 | ✅ |
| React 18 | MIT | ✅ |
| React Flow 11 | MIT | ✅ |
| Vite 5 | MIT | ✅ |
| TypeScript 5 | Apache 2.0 | ✅ |

운영 출시 시점에 의존성 audit 재실행 권장 (transitive까지 SBOM 작성).

## 관련 문서

- 본 프로젝트 PoC 계획서: `~/.claude/plans/hsms-log-misty-dove.md`
- TAS 프로젝트 (HSMS 코드 출처): `e:/workspace/TAS/`

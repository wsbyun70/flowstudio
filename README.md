# FlowStudio

반도체 공정 설비 통신(HSMS/SECS-GEM) 비즈니스 로직을 **현장 엔지니어가 직접 그래프로 작성·배포**할 수 있는 비주얼 도구.

- **Frontend**: React 18 + React Flow (MIT)
- **Backend**: Spring Boot 2.7 + Java 8 (Apache 2.0)
- **현재 상태**: PoC 완료 + 본 제품 마일스톤 3개 (시나리오 C, 정적 분석, 인증/권한)
- **라이센스**: 모든 의존성 MIT / BSD / Apache 2.0 — **상업적 재판매 자유**

## 빠른 실행

### 사전 요구
- JDK 1.8 (예: `E:\jdk8`)
- Maven 3.9+ (예: `E:\maven`)
- Node.js 18+ (예: `C:\Program Files\nodejs`)

### 백엔드
```bash
cd flowstudio-backend
mvn spring-boot:run
# http://localhost:8080
```

### 프론트엔드
```bash
cd flowstudio-frontend
npm install   # 첫 1회만
npm run dev
# http://127.0.0.1:5173
```

### 브라우저 접속
http://127.0.0.1:5173 → 로그인 화면 → 데모 계정:

| 계정 | 비밀번호 | 권한 |
|---|---|---|
| `admin` | `admin123` | ADMIN — 모든 그래프 자유 |
| `user` | `user123` | USER — 본인 owner만 |

## 디렉토리 구조

```
flowstudio/
├─ README.md                     ← 이 파일
├─ PROGRESS.md                   ← 진행 상황 + 다음 작업 + 설계 결정
├─ .gitignore
│
├─ flowstudio-backend/            (Spring Boot)
│  ├─ pom.xml
│  ├─ README.md                   ← 백엔드 빌드/실행 가이드
│  └─ src/
│     ├─ main/
│     │  ├─ java/com/flowstudio/
│     │  │  ├─ FlowstudioApplication.java
│     │  │  ├─ auth/              ← Spring Security + 사용자 관리
│     │  │  ├─ engine/            ← FlowNode 인터프리터 + 검증
│     │  │  ├─ hsms/              ← HSMS-SS 프로토콜 (TAS에서 복사)
│     │  │  ├─ node/              ← 8개 노드 구현
│     │  │  ├─ rest/              ← REST 컨트롤러 + CORS
│     │  │  └─ ws/                ← WebSocket (실행 상태 push)
│     │  └─ resources/
│     │     ├─ application.yml
│     │     └─ schema.sql         ← H2 스키마 (users + production_event)
│     └─ test/                    ← 63 통합 테스트
│
└─ flowstudio-frontend/           (Vite + React)
   ├─ package.json
   ├─ README.md                   ← 프론트엔드 가이드
   └─ src/
      ├─ App.tsx                  ← 인증 게이트 + 상태 관리
      ├─ types.ts                 ← TypeScript 타입
      ├─ index.css
      ├─ api/restClient.ts        ← REST + WebSocket 클라이언트
      ├─ ws/wsClient.ts
      └─ components/
         ├─ Canvas.tsx            ← React Flow 캔버스
         ├─ NodePalette.tsx       ← 좌측 노드 팔레트
         ├─ PropertyPanel.tsx     ← 우측 속성 폼 (NodeSchema 동적)
         └─ LoginScreen.tsx       ← 로그인 화면
```

## 현재 등록된 노드 (8개)

| ID | 카테고리 | 역할 |
|---|---|---|
| `util.log` | Util | UI/로그 출력 |
| `logic.parse-body` | Logic | dot notation으로 input map에서 필드 추출 |
| `db.insert` | DB | JdbcTemplate으로 SQL INSERT (column whitelist 검증) |
| `external.http-post` | External | RestTemplate으로 JSON POST |
| `external.on-http-request` | Trigger | HttpServer 띄워 외부 HTTP POST 수신 |
| `hsms.on-equipment-message` | Trigger | HSMS PASSIVE — 설비에서 보낸 메시지 트리거 |
| `hsms.send-primary` | HSMS | S2F41 등 primary 송신 + (옵션) W-bit reply 동기 대기 |

새 노드 추가: `FlowNode` 인터페이스 구현 + `@Component` 한 줄. `NodeRegistry`가 자동 수집해 `/api/nodes` 및 UI 팔레트에 노출.

## 검증된 핵심 시나리오

| 시나리오 | 흐름 | 검증 |
|---|---|---|
| **A** | 설비 S6F11 → DB INSERT + 외부 HTTP 알림 | `E2EScenarioTest` |
| **C** | 외부 HTTP → S2F41 RCMD → reply 캡처 | `ScenarioCTest` |

## 빌드/테스트 검증

```bash
# 백엔드 — 63 테스트 통과 기준
cd flowstudio-backend
mvn clean test

# 프론트엔드 — TypeScript + Vite 빌드 통과 기준
cd flowstudio-frontend
npm run build
```

## 다음 진행 시점에 보는 문서

**[PROGRESS.md](PROGRESS.md)** — 진행한 마일스톤, 다음 작업 후보, 핵심 설계 결정, 알려진 한계.

## 라이센스

본 프로젝트는 미정. 모든 의존성은 상업 재판매 안전 (MIT / BSD / Apache 2.0).

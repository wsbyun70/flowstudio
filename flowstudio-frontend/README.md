# flowstudio-frontend

React 18 + Vite + React Flow 기반 그래프 에디터 SPA.

## 실행

```bash
cd flowstudio-frontend
npm install
npm run dev
```

기본적으로 `http://127.0.0.1:5173` 에서 띄워지며, 백엔드 (`http://127.0.0.1:8080`)가 실행 중이어야 노드 카탈로그와 그래프 저장/배포가 동작합니다.

## 기능

- **NodePalette (좌측)** — `/api/nodes`에서 노드 카탈로그 로드. 카테고리별 그룹핑.
- **Canvas (가운데)** — React Flow 캔버스. 팔레트에서 드래그/드롭, 노드 간 connect, 다중 선택/삭제.
- **PropertyPanel (우측)** — 선택된 노드의 NodeSchema 기반 동적 폼.
- **Execution Log (하단)** — WebSocket으로 받은 노드 실행 이벤트 (최근 50건).
- **Active node highlight** — STARTED/COMPLETED 이벤트 시 노드를 1초간 강조.
- **툴바**: Graph ID 입력 + Load / Save / Deploy / Undeploy / Clear.

## 백엔드 의존

| 기능 | 엔드포인트 |
|---|---|
| 노드 카탈로그 | `GET /api/nodes` |
| 그래프 로드 | `GET /api/graphs/{id}` |
| 그래프 저장 | `PUT /api/graphs/{id}` |
| 그래프 배포 | `POST /api/graphs/{id}/deploy` |
| 그래프 해제 | `POST /api/graphs/{id}/undeploy` |
| 실행 이벤트 | `WS /ws/execution` |

CORS는 백엔드의 `CorsConfig` 에서 `localhost:*` 허용.

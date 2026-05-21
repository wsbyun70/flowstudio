import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  addEdge,
  applyEdgeChanges,
  applyNodeChanges,
  type Edge,
  type EdgeChange,
  type Node,
  type NodeChange,
  type Connection,
} from 'reactflow';
import { ApiError, api } from './api/restClient';
import { ExecutionSocket } from './ws/wsClient';
import type {
  AuthUser,
  ExecutionEvent,
  GraphDef,
  GraphEdge,
  GraphNode,
  NodeInfo,
  ValidationIssue,
  ValidationResult,
} from './types';
import { Canvas } from './components/Canvas';
import { LoginScreen } from './components/LoginScreen';
import { NodePalette } from './components/NodePalette';
import { PropertyPanel } from './components/PropertyPanel';

const ACTIVE_HIGHLIGHT_MS = 1000;
const VALIDATION_DEBOUNCE_MS = 300;

let nodeCounter = 0;

function genNodeId(type: string): string {
  nodeCounter += 1;
  const short = type.split('.').pop() || 'n';
  return `${short}-${Date.now().toString(36)}-${nodeCounter}`;
}

function toReactFlowNode(catalogEntry: NodeInfo | undefined, gn: GraphNode): Node {
  return {
    id: gn.id,
    type: 'default',
    position: gn.position ?? { x: 100, y: 100 },
    data: {
      type: gn.type,
      properties: gn.properties ?? {},
      label: `${catalogEntry?.displayName ?? gn.type}\n[${gn.id}]`,
    },
  };
}

function toGraphNode(n: Node): GraphNode {
  const d = (n.data ?? {}) as { type?: string; properties?: Record<string, unknown> };
  return {
    id: n.id,
    type: d.type ?? 'unknown',
    position: n.position,
    properties: d.properties ?? {},
  };
}

function toGraphEdge(e: Edge): GraphEdge {
  return {
    id: e.id,
    source: e.source,
    sourcePort: e.sourceHandle ?? 'out',
    target: e.target,
    targetPort: e.targetHandle ?? 'in',
  };
}

const EMPTY_VALIDATION: ValidationResult = {
  issues: [],
  valid: true,
  errorCount: 0,
  warningCount: 0,
};

export default function App() {
  const [user, setUser] = useState<AuthUser | null>(null);
  const [authChecked, setAuthChecked] = useState(false);
  const [catalog, setCatalog] = useState<NodeInfo[]>([]);
  const [graphId, setGraphId] = useState('demo-1');
  const [nodes, setNodes] = useState<Node[]>([]);
  const [edges, setEdges] = useState<Edge[]>([]);
  const [selectedNodeId, setSelectedNodeId] = useState<string | null>(null);
  const [selectedNodeType, setSelectedNodeType] = useState<string | null>(null);
  const [activeNodeIds, setActiveNodeIds] = useState<Set<string>>(new Set());
  const [status, setStatus] = useState<{ message: string; ok: boolean }>({
    message: 'Idle',
    ok: true,
  });
  const [deployed, setDeployed] = useState(false);
  const [eventLog, setEventLog] = useState<ExecutionEvent[]>([]);
  const [validation, setValidation] = useState<ValidationResult>(EMPTY_VALIDATION);
  const socketRef = useRef<ExecutionSocket | null>(null);
  const highlightTimers = useRef<Map<string, number>>(new Map());
  const validateTimer = useRef<number | null>(null);

  useEffect(() => {
    api
      .me()
      .then((u) => setUser(u))
      .catch(() => setUser(null))
      .finally(() => setAuthChecked(true));
  }, []);

  useEffect(() => {
    if (!user) return;

    api
      .listNodes()
      .then((list) => setCatalog(list))
      .catch((e) => setStatus({ message: `Catalog load failed: ${e.message}`, ok: false }));

    const socket = new ExecutionSocket();
    socketRef.current = socket;
    socket.start();
    const unsub = socket.subscribe((event) => {
      handleExecutionEvent(event);
    });
    return () => {
      unsub();
      socket.stop();
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [user]);

  const handleExecutionEvent = (event: ExecutionEvent) => {
    setEventLog((prev) => [event, ...prev].slice(0, 50));
    if (event.status === 'STARTED' || event.status === 'COMPLETED') {
      setActiveNodeIds((prev) => {
        const next = new Set(prev);
        next.add(event.nodeId);
        return next;
      });
      const existing = highlightTimers.current.get(event.nodeId);
      if (existing) window.clearTimeout(existing);
      const handle = window.setTimeout(() => {
        setActiveNodeIds((prev) => {
          const next = new Set(prev);
          next.delete(event.nodeId);
          return next;
        });
        highlightTimers.current.delete(event.nodeId);
      }, ACTIVE_HIGHLIGHT_MS);
      highlightTimers.current.set(event.nodeId, handle);
    }
  };

  const buildGraphDef = useCallback((): GraphDef => ({
    id: graphId,
    name: graphId,
    version: 1,
    nodes: nodes.map(toGraphNode),
    edges: edges.map(toGraphEdge),
  }), [graphId, nodes, edges]);

  // Debounced backend validation on every graph change
  useEffect(() => {
    if (catalog.length === 0) return;
    if (validateTimer.current) window.clearTimeout(validateTimer.current);
    validateTimer.current = window.setTimeout(() => {
      api
        .validate(buildGraphDef())
        .then((vr) => setValidation(vr))
        .catch(() => {
          // ignore — validation is best-effort
        });
    }, VALIDATION_DEBOUNCE_MS);
    return () => {
      if (validateTimer.current) window.clearTimeout(validateTimer.current);
    };
  }, [nodes, edges, graphId, catalog, buildGraphDef]);

  const issuesByNode = useMemo(() => {
    const errorNodeIds = new Set<string>();
    const warningNodeIds = new Set<string>();
    const perNode = new Map<string, ValidationIssue[]>();
    for (const issue of validation.issues) {
      if (issue.nodeId) {
        if (issue.level === 'ERROR') errorNodeIds.add(issue.nodeId);
        else warningNodeIds.add(issue.nodeId);
        if (!perNode.has(issue.nodeId)) perNode.set(issue.nodeId, []);
        perNode.get(issue.nodeId)!.push(issue);
      }
    }
    return { errorNodeIds, warningNodeIds, perNode };
  }, [validation]);

  const onNodesChange = useCallback(
    (changes: NodeChange[]) => setNodes((ns) => applyNodeChanges(changes, ns)),
    [],
  );
  const onEdgesChange = useCallback(
    (changes: EdgeChange[]) => setEdges((es) => applyEdgeChanges(changes, es)),
    [],
  );
  const onConnect = useCallback(
    (conn: Connection) =>
      setEdges((es) =>
        addEdge(
          {
            id: `e-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 6)}`,
            ...conn,
          },
          es,
        ),
      ),
    [],
  );

  const onDropNode = useCallback(
    (type: string, displayName: string, position: { x: number; y: number }) => {
      const meta = catalog.find((n) => n.id === type);
      const id = genNodeId(type);
      const defaultProps: Record<string, unknown> = {};
      meta?.schema.properties.forEach((sp) => {
        defaultProps[sp.name] = sp.defaultValue;
      });
      const node: Node = {
        id,
        type: 'default',
        position,
        data: {
          type,
          properties: defaultProps,
          label: `${displayName}\n[${id}]`,
        },
      };
      setNodes((ns) => ns.concat(node));
    },
    [catalog],
  );

  const onSelectNode = useCallback((id: string | null, type: string | null) => {
    setSelectedNodeId(id);
    setSelectedNodeType(type);
  }, []);

  const updateProperties = useCallback((nextProps: Record<string, unknown>) => {
    if (!selectedNodeId) return;
    setNodes((ns) =>
      ns.map((n) =>
        n.id === selectedNodeId
          ? { ...n, data: { ...n.data, properties: nextProps } }
          : n,
      ),
    );
  }, [selectedNodeId]);

  const currentProperties =
    selectedNodeId
      ? (((nodes.find((n) => n.id === selectedNodeId)?.data as { properties?: Record<string, unknown> } | undefined)?.properties) ?? {})
      : {};

  const selectedNodeIssues = selectedNodeId ? issuesByNode.perNode.get(selectedNodeId) ?? [] : [];

  const handleError = (e: unknown, prefix: string) => {
    if (e instanceof ApiError && e.status === 401) {
      setUser(null);
      return;
    }
    setStatus({ message: `${prefix}: ${(e as Error).message}`, ok: false });
  };

  const doSave = async () => {
    try {
      const g = buildGraphDef();
      const res = await api.saveGraph(graphId, g);
      setValidation(res.validation);
      const errs = res.validation.errorCount;
      const warns = res.validation.warningCount;
      const tail = errs || warns ? ` (${errs} errors, ${warns} warnings)` : '';
      setStatus({
        message: `Saved: ${res.nodes} nodes, ${res.edges} edges${tail}`,
        ok: errs === 0,
      });
    } catch (e: unknown) {
      handleError(e, 'Save failed');
    }
  };

  const doLoad = async () => {
    try {
      const g = await api.loadGraph(graphId);
      const rfNodes = g.nodes.map((gn) => toReactFlowNode(catalog.find((c) => c.id === gn.type), gn));
      const rfEdges: Edge[] = g.edges.map((ge) => ({
        id: ge.id,
        source: ge.source,
        target: ge.target,
        sourceHandle: ge.sourcePort,
        targetHandle: ge.targetPort,
      }));
      setNodes(rfNodes);
      setEdges(rfEdges);
      setStatus({ message: `Loaded ${g.nodes.length} nodes`, ok: true });
    } catch (e: unknown) {
      handleError(e, 'Load failed');
    }
  };

  const doDeploy = async () => {
    if (!validation.valid) {
      setStatus({
        message: `Deploy blocked: ${validation.errorCount} validation error(s). Fix them first.`,
        ok: false,
      });
      return;
    }
    try {
      await doSave();
      const res = await api.deploy(graphId);
      setDeployed(res.deployed);
      if (res.validation) setValidation(res.validation);
      setStatus({ message: `Deployed: ${graphId}`, ok: true });
    } catch (e: unknown) {
      if (e instanceof ApiError && e.status === 400 && e.body && typeof e.body === 'object') {
        const body = e.body as { validation?: ValidationResult };
        if (body.validation) setValidation(body.validation);
        setStatus({
          message: `Deploy rejected by server: ${body.validation?.errorCount ?? 0} error(s).`,
          ok: false,
        });
      } else {
        handleError(e, 'Deploy failed');
      }
    }
  };

  const doUndeploy = async () => {
    try {
      const res = await api.undeploy(graphId);
      setDeployed(res.deployed);
      setStatus({ message: `Undeployed: ${graphId}`, ok: true });
    } catch (e: unknown) {
      handleError(e, 'Undeploy failed');
    }
  };

  const doClear = () => {
    setNodes([]);
    setEdges([]);
    setSelectedNodeId(null);
    setSelectedNodeType(null);
    setValidation(EMPTY_VALIDATION);
    setStatus({ message: 'Canvas cleared (not saved)', ok: true });
  };

  const doLogout = async () => {
    try {
      await api.logout();
    } catch {
      // ignore — clear state regardless
    }
    setUser(null);
    setCatalog([]);
    setNodes([]);
    setEdges([]);
    setValidation(EMPTY_VALIDATION);
    setEventLog([]);
    setDeployed(false);
  };

  if (!authChecked) {
    return <div className="auth-loading">Loading...</div>;
  }
  if (!user) {
    return <LoginScreen onLogin={setUser} />;
  }

  const graphLevelIssues = validation.issues.filter((i) => !i.nodeId && !i.edgeId);
  const isAdmin = user.roles.includes('ADMIN');

  return (
    <div className="app-root">
      <header className="app-header">
        <div className="app-title-row">
          <div className="app-title">FlowStudio</div>
          <div className="user-info">
            <span className="user-name">{user.username}</span>
            <span className={isAdmin ? 'user-role admin' : 'user-role user'}>
              {isAdmin ? 'ADMIN' : 'USER'}
            </span>
            <button className="logout-btn" onClick={doLogout}>Sign out</button>
          </div>
        </div>
        <div className="toolbar">
          <label className="graph-id">
            Graph ID:
            <input
              value={graphId}
              onChange={(e) => setGraphId(e.target.value)}
              placeholder="e.g. demo-1"
            />
          </label>
          <button onClick={doLoad}>Load</button>
          <button onClick={doSave}>Save</button>
          <button
            className="primary"
            onClick={doDeploy}
            disabled={!validation.valid}
            title={!validation.valid ? `${validation.errorCount} error(s) — fix before deploying` : 'Deploy graph'}
          >
            Deploy
          </button>
          <button onClick={doUndeploy}>Undeploy</button>
          <button onClick={doClear}>Clear</button>
          <span className={deployed ? 'deploy-badge on' : 'deploy-badge off'}>
            {deployed ? 'Deployed' : 'Not deployed'}
          </span>
          <span
            className={
              validation.errorCount > 0
                ? 'validation-badge err'
                : validation.warningCount > 0
                ? 'validation-badge warn'
                : 'validation-badge ok'
            }
            title={validation.issues.map((i) => `${i.level} ${i.code}: ${i.message}`).join('\n')}
          >
            {validation.errorCount === 0 && validation.warningCount === 0
              ? '✓ valid'
              : `${validation.errorCount} errors / ${validation.warningCount} warnings`}
          </span>
        </div>
        <div className={status.ok ? 'status-line ok' : 'status-line err'}>
          {status.message}
        </div>
        {graphLevelIssues.length > 0 && (
          <div className="graph-issues">
            {graphLevelIssues.map((i, idx) => (
              <div key={idx} className={`graph-issue ${i.level.toLowerCase()}`}>
                <b>{i.level}</b> {i.code}: {i.message}
              </div>
            ))}
          </div>
        )}
      </header>

      <main className="app-main">
        <NodePalette nodes={catalog} />
        <Canvas
          nodes={nodes}
          edges={edges}
          activeNodeIds={activeNodeIds}
          errorNodeIds={issuesByNode.errorNodeIds}
          warningNodeIds={issuesByNode.warningNodeIds}
          onNodesChange={onNodesChange}
          onEdgesChange={onEdgesChange}
          onConnect={onConnect}
          onDropNode={onDropNode}
          onSelectNode={onSelectNode}
        />
        <PropertyPanel
          nodeId={selectedNodeId}
          nodeType={selectedNodeType}
          properties={currentProperties}
          catalog={catalog}
          issues={selectedNodeIssues}
          onChange={updateProperties}
        />
      </main>

      <footer className="app-footer">
        <div className="footer-title">Execution Log (latest 50)</div>
        <div className="event-log">
          {eventLog.length === 0 && <div className="event-empty">No events yet.</div>}
          {eventLog.map((ev, i) => (
            <div key={i} className={`event-row status-${ev.status.toLowerCase()}`}>
              <span className="event-status">{ev.status}</span>
              <span className="event-node">{ev.nodeType} [{ev.nodeId}]</span>
              {ev.errorMessage && <span className="event-error">{ev.errorMessage}</span>}
            </div>
          ))}
        </div>
      </footer>
    </div>
  );
}

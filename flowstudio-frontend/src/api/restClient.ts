import type { AuthUser, GraphDef, NodeInfo, ValidationResult } from '../types';

const BASE = 'http://127.0.0.1:8080';

export class ApiError extends Error {
  readonly status: number;
  readonly body: unknown;
  constructor(status: number, message: string, body: unknown) {
    super(message);
    this.status = status;
    this.body = body;
  }
}

async function send<T>(path: string, init?: RequestInit): Promise<T> {
  const resp = await fetch(BASE + path, {
    headers: { 'Content-Type': 'application/json' },
    credentials: 'include',
    ...init,
  });
  if (!resp.ok) {
    let body: unknown = null;
    try {
      body = await resp.json();
    } catch {
      try { body = await resp.text(); } catch { /* ignore */ }
    }
    throw new ApiError(resp.status, `${resp.status} ${resp.statusText}`, body);
  }
  if (resp.status === 204) return undefined as T;
  const ct = resp.headers.get('content-type') || '';
  if (ct.includes('application/json')) {
    return resp.json() as Promise<T>;
  }
  return (await resp.text()) as unknown as T;
}

export const api = {
  login: (username: string, password: string) =>
    send<AuthUser>('/api/auth/login', {
      method: 'POST',
      body: JSON.stringify({ username, password }),
    }),
  logout: () => send<void>('/api/auth/logout', { method: 'POST' }),
  me: () => send<AuthUser>('/api/auth/me'),

  listNodes: () => send<NodeInfo[]>('/api/nodes'),

  listGraphs: () => send<GraphDef[]>('/api/graphs'),
  loadGraph: (id: string) => send<GraphDef>(`/api/graphs/${id}`),
  saveGraph: (id: string, graph: GraphDef) =>
    send<{
      id: string;
      nodes: number;
      edges: number;
      validation: ValidationResult;
    }>(`/api/graphs/${id}`, {
      method: 'PUT',
      body: JSON.stringify(graph),
    }),
  deleteGraph: (id: string) =>
    send<void>(`/api/graphs/${id}`, { method: 'DELETE' }),

  validate: (graph: GraphDef) =>
    send<ValidationResult>('/api/graphs/validate', {
      method: 'POST',
      body: JSON.stringify(graph),
    }),

  deploy: (id: string) =>
    send<{ id: string; deployed: boolean; validation?: ValidationResult }>(
      `/api/graphs/${id}/deploy`,
      { method: 'POST' },
    ),
  undeploy: (id: string) =>
    send<{ id: string; deployed: boolean }>(`/api/graphs/${id}/undeploy`, {
      method: 'POST',
    }),
  status: (id: string) =>
    send<{ id: string; deployed: boolean }>(`/api/graphs/${id}/status`),
};

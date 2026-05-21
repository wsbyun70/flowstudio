import type { ExecutionEvent } from '../types';

const WS_URL = 'ws://127.0.0.1:8080/ws/execution';
const RECONNECT_DELAY_MS = 2000;

type Listener = (event: ExecutionEvent) => void;

export class ExecutionSocket {
  private socket: WebSocket | null = null;
  private listeners: Set<Listener> = new Set();
  private closedByUser = false;

  start() {
    this.closedByUser = false;
    this.connect();
  }

  stop() {
    this.closedByUser = true;
    if (this.socket) {
      this.socket.close();
      this.socket = null;
    }
  }

  subscribe(listener: Listener): () => void {
    this.listeners.add(listener);
    return () => this.listeners.delete(listener);
  }

  private connect() {
    try {
      this.socket = new WebSocket(WS_URL);
    } catch (e) {
      this.scheduleReconnect();
      return;
    }

    this.socket.onmessage = (msg) => {
      try {
        const event = JSON.parse(msg.data) as ExecutionEvent;
        this.listeners.forEach((l) => l(event));
      } catch (e) {
        console.warn('WS parse error:', e);
      }
    };
    this.socket.onclose = () => {
      this.socket = null;
      if (!this.closedByUser) this.scheduleReconnect();
    };
    this.socket.onerror = () => {
      // onclose will follow
    };
  }

  private scheduleReconnect() {
    setTimeout(() => {
      if (!this.closedByUser) this.connect();
    }, RECONNECT_DELAY_MS);
  }
}

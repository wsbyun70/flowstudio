package com.flowstudio.hsms;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * Manages one ACTIVE HsmsClient per graph. Multiple nodes in the same graph
 * share a single TCP connection (avoiding repeated SELECT exchanges) and can
 * each register a DataMessageListener to receive incoming traffic.
 *
 * Lifecycle:
 *   - First {@link #connect(String, String, int, short)} call for a graph opens the connection
 *     and performs the SELECT handshake (synchronous).
 *   - Subsequent calls with identical host/port/sessionId return the same client.
 *   - If host/port/sessionId differs from the previously cached value for that
 *     graph, the old connection is closed and a new one opened.
 *   - {@link #release(String)} closes the connection — called from the graph's
 *     undeploy hook via NodeContext.registerTrigger.
 */
@Component
public class HsmsConnectionPool {

    private static final Logger log = LoggerFactory.getLogger(HsmsConnectionPool.class);

    private final ConcurrentHashMap<String, Entry> entries = new ConcurrentHashMap<>();

    public synchronized HsmsClient connect(String graphId, String host, int port, short sessionId) throws IOException {
        Entry e = entries.get(graphId);
        if (e != null && e.matches(host, port, sessionId)) {
            if (e.client.getState() == HsmsClient.State.SELECTED
                    || e.client.getState() == HsmsClient.State.NOT_SELECTED) {
                return e.client;
            }
            // existing was closed — drop and recreate
            entries.remove(graphId);
        } else if (e != null) {
            log.info("HSMS pool: closing stale connection for graph={} (params changed)", graphId);
            closeQuietly(e.client);
            entries.remove(graphId);
        }

        Entry fresh = new Entry(host, port, sessionId);
        fresh.client = new HsmsClient(host, port, sessionId);
        fresh.client.setDataMessageListener(msg -> dispatchToListeners(fresh, msg));
        fresh.client.start();
        entries.put(graphId, fresh);
        log.info("HSMS pool: opened connection for graph={} target={}:{} sessionId={}",
                graphId, host, port, sessionId & 0xFFFF);
        return fresh.client;
    }

    public void addListener(String graphId, HsmsClient.DataMessageListener listener) {
        Entry e = entries.get(graphId);
        if (e == null) return;
        e.listeners.add(listener);
    }

    public void removeListener(String graphId, HsmsClient.DataMessageListener listener) {
        Entry e = entries.get(graphId);
        if (e == null) return;
        e.listeners.remove(listener);
    }

    public synchronized void release(String graphId) {
        Entry e = entries.remove(graphId);
        if (e == null) return;
        closeQuietly(e.client);
        log.info("HSMS pool: released connection for graph={}", graphId);
    }

    public boolean isConnected(String graphId) {
        Entry e = entries.get(graphId);
        return e != null && e.client != null
                && (e.client.getState() == HsmsClient.State.SELECTED
                        || e.client.getState() == HsmsClient.State.NOT_SELECTED);
    }

    private static void dispatchToListeners(Entry entry, HsmsMessage msg) {
        for (HsmsClient.DataMessageListener l : entry.listeners) {
            try {
                l.onDataMessage(msg);
            } catch (RuntimeException ex) {
                log.warn("listener dispatch error", ex);
            }
        }
    }

    private static void closeQuietly(HsmsClient client) {
        if (client == null) return;
        try {
            client.close();
        } catch (IOException ignore) { /* swallow */ }
    }

    private static final class Entry {
        final String host;
        final int port;
        final short sessionId;
        final Set<HsmsClient.DataMessageListener> listeners = new CopyOnWriteArraySet<>();
        HsmsClient client;

        Entry(String host, int port, short sessionId) {
            this.host = host;
            this.port = port;
            this.sessionId = sessionId;
        }

        boolean matches(String otherHost, int otherPort, short otherSessionId) {
            return port == otherPort
                    && sessionId == otherSessionId
                    && (host == null ? otherHost == null : host.equals(otherHost));
        }
    }
}

package com.flowstudio.hsms;

import java.io.Closeable;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * HSMS-SS server (PASSIVE listening). Copied from TAS without behavior change.
 */
public class HsmsServer implements Closeable {

    private static final Logger log = LoggerFactory.getLogger(HsmsServer.class);

    public enum Mode { ACTIVE, PASSIVE }

    private final String host;
    private final int    port;
    private final Mode   mode;
    private final short  sessionId;
    private final HsmsClient.DataMessageListener dataListener;

    private ServerSocket serverSocket;
    private Thread acceptThread;
    private final List<HsmsClient> connections = Collections.synchronizedList(new ArrayList<HsmsClient>());
    private volatile boolean running;

    public HsmsServer(int port, short sessionId, HsmsClient.DataMessageListener dataListener) {
        this(null, port, Mode.PASSIVE, sessionId, dataListener);
    }

    public HsmsServer(String host, int port, Mode mode, short sessionId, HsmsClient.DataMessageListener dataListener) {
        this.host = host;
        this.port = port;
        this.mode = mode;
        this.sessionId = sessionId;
        this.dataListener = dataListener;
    }

    public Mode getMode() { return mode; }

    public List<HsmsClient> getConnections() {
        synchronized (connections) {
            return new ArrayList<HsmsClient>(connections);
        }
    }

    public synchronized void start() throws IOException {
        if (running) throw new IllegalStateException("Already running");
        running = true;

        if (mode == Mode.PASSIVE) {
            serverSocket = new ServerSocket(port);
            log.info("HsmsServer PASSIVE listening on port {}", port);
            acceptThread = new Thread(new Runnable() {
                @Override public void run() { acceptLoop(); }
            }, "HsmsServer-Accept");
            acceptThread.setDaemon(true);
            acceptThread.start();
        } else {
            HsmsClient c = new HsmsClient(host, port, sessionId);
            c.setDataMessageListener(dataListener);
            c.start();
            connections.add(c);
            log.info("HsmsServer ACTIVE connected to {}:{}", host, port);
        }
    }

    private void acceptLoop() {
        try {
            while (running) {
                Socket socket = serverSocket.accept();
                log.info("HsmsServer accepted: {}", socket.getRemoteSocketAddress());
                HsmsClient c = new HsmsClient(socket, sessionId);
                c.setDataMessageListener(dataListener);
                try {
                    c.start();
                    connections.add(c);
                } catch (IOException e) {
                    log.warn("HsmsServer connection start failed", e);
                    try { c.close(); } catch (IOException ignore) {}
                }
                pruneClosedConnections();
            }
        } catch (IOException e) {
            if (running) log.warn("HsmsServer accept error", e);
        }
    }

    private void pruneClosedConnections() {
        synchronized (connections) {
            Iterator<HsmsClient> it = connections.iterator();
            while (it.hasNext()) {
                HsmsClient c = it.next();
                if (c.getState() == HsmsClient.State.CLOSED) it.remove();
            }
        }
    }

    @Override
    public synchronized void close() throws IOException {
        if (!running) return;
        running = false;
        if (serverSocket != null) try { serverSocket.close(); } catch (IOException ignore) {}
        synchronized (connections) {
            for (HsmsClient c : connections) {
                try { c.close(); } catch (IOException ignore) {}
            }
            connections.clear();
        }
        log.info("HsmsServer closed");
    }
}

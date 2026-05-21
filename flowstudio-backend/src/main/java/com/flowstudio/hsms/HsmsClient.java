package com.flowstudio.hsms;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * HSMS-SS single-connection client. Copied from TAS without behavior change.
 */
public class HsmsClient implements Closeable {

    private static final Logger log = LoggerFactory.getLogger(HsmsClient.class);

    public enum Mode { ACTIVE, PASSIVE }
    public enum State { NOT_CONNECTED, NOT_SELECTED, SELECTED, CLOSED }

    public static final long DEFAULT_LINKTEST_INTERVAL_MS = 30_000L;
    public static final long DEFAULT_T6_REPLY_TIMEOUT_MS  = 5_000L;

    public interface DataMessageListener {
        void onDataMessage(HsmsMessage msg);
    }

    private final String host;
    private final int    port;
    private final Mode   mode;
    private final short  sessionId;
    private final long   linktestIntervalMs;
    private final long   t6ReplyTimeoutMs;

    private Socket             socket;
    private ServerSocket       passiveServerSocket;
    private DataInputStream    in;
    private DataOutputStream   out;

    private volatile State state = State.NOT_CONNECTED;
    private final AtomicInteger sysBytesGen = new AtomicInteger(1);

    private final ConcurrentHashMap<Integer, PendingReply> pendingReplies = new ConcurrentHashMap<>();

    private Thread receiverThread;
    private Thread linktestThread;
    private volatile DataMessageListener dataListener;

    public HsmsClient(String host, int port, short sessionId) {
        this(host, port, Mode.ACTIVE, sessionId, DEFAULT_LINKTEST_INTERVAL_MS, DEFAULT_T6_REPLY_TIMEOUT_MS);
    }

    public HsmsClient(int port, short sessionId) {
        this(null, port, Mode.PASSIVE, sessionId, DEFAULT_LINKTEST_INTERVAL_MS, DEFAULT_T6_REPLY_TIMEOUT_MS);
    }

    public HsmsClient(String host, int port, Mode mode, short sessionId,
            long linktestIntervalMs, long t6ReplyTimeoutMs) {
        this.host = host;
        this.port = port;
        this.mode = mode;
        this.sessionId = sessionId;
        this.linktestIntervalMs = linktestIntervalMs;
        this.t6ReplyTimeoutMs   = t6ReplyTimeoutMs;
    }

    HsmsClient(Socket acceptedSocket, short sessionId) {
        this(null, acceptedSocket.getPort(), Mode.PASSIVE, sessionId,
                DEFAULT_LINKTEST_INTERVAL_MS, DEFAULT_T6_REPLY_TIMEOUT_MS);
        this.socket = acceptedSocket;
    }

    public State getState() { return state; }
    public Mode  getMode()  { return mode; }

    public void setDataMessageListener(DataMessageListener listener) { this.dataListener = listener; }

    public synchronized void start() throws IOException {
        if (state != State.NOT_CONNECTED) {
            throw new IllegalStateException("Already started: state=" + state);
        }

        if (socket == null) {
            if (mode == Mode.ACTIVE) {
                log.info("HsmsClient ACTIVE connecting to {}:{}", host, port);
                socket = new Socket(host, port);
            } else {
                log.info("HsmsClient PASSIVE listening on port {}", port);
                passiveServerSocket = new ServerSocket(port);
                socket = passiveServerSocket.accept();
                log.info("HsmsClient PASSIVE accepted: {}", socket.getRemoteSocketAddress());
            }
        }
        in  = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
        out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
        state = State.NOT_SELECTED;

        receiverThread = new Thread(new Runnable() {
            @Override public void run() { receiverLoop(); }
        }, "HsmsClient-Receiver");
        receiverThread.setDaemon(true);
        receiverThread.start();

        if (mode == Mode.ACTIVE) {
            int sb = sysBytesGen.getAndIncrement();
            PendingReply reply = registerReply(sb);
            try {
                sendMessage(HsmsMessage.selectReq(sessionId, sb));
                HsmsMessage rsp = reply.await(t6ReplyTimeoutMs);
                if (rsp == null) {
                    throw new IOException("Select.rsp timeout");
                }
                if (rsp.headerByte3 != HsmsMessage.SelectStatus_Accept) {
                    throw new IOException("Select rejected: status=" + rsp.headerByte3);
                }
                state = State.SELECTED;
                log.info("HsmsClient ACTIVE selected");
            } catch (Exception e) {
                closeQuietly();
                if (e instanceof IOException) throw (IOException) e;
                throw new IOException("Select failed", e);
            }
        }

        if (linktestIntervalMs > 0) {
            linktestThread = new Thread(new Runnable() {
                @Override public void run() { linktestLoop(); }
            }, "HsmsClient-Linktest");
            linktestThread.setDaemon(true);
            linktestThread.start();
        }
    }

    public boolean awaitSelected(long timeoutMs) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (state != State.SELECTED && state != State.CLOSED) {
            long remain = deadline - System.currentTimeMillis();
            if (remain <= 0) return false;
            Thread.sleep(Math.min(50L, remain));
        }
        return state == State.SELECTED;
    }

    public void sendDataMessage(HsmsMessage msg) throws IOException {
        if (state != State.SELECTED) {
            throw new IOException("Not selected (state=" + state + ")");
        }
        if (msg.sType != HsmsMessage.SType_DataMessage) {
            throw new IOException("Not a data message (sType=" + msg.sType + ")");
        }
        sendMessage(msg);
    }

    public int nextSystemBytes() { return sysBytesGen.getAndIncrement(); }

    private synchronized void sendMessage(HsmsMessage msg) throws IOException {
        if (out == null) throw new IOException("Connection closed");
        out.write(msg.encode());
        out.flush();
        log.debug("HSMS send: {}", msg);
    }

    private void receiverLoop() {
        try {
            while (state != State.CLOSED) {
                HsmsMessage msg = HsmsMessage.read(in);
                if (msg == null) {
                    log.info("HSMS connection closed by peer");
                    break;
                }
                log.debug("HSMS recv: {}", msg);
                handleMessage(msg);
            }
        } catch (IOException e) {
            if (state != State.CLOSED) log.warn("HSMS receiver error: {}", e.getMessage());
        }
        closeQuietly();
    }

    private void handleMessage(HsmsMessage msg) throws IOException {
        switch (msg.sType) {
            case HsmsMessage.SType_SelectReq: {
                if (state == State.NOT_SELECTED) {
                    sendMessage(HsmsMessage.selectRsp(sessionId, msg.systemBytes, HsmsMessage.SelectStatus_Accept));
                    state = State.SELECTED;
                    log.info("HsmsClient PASSIVE selected (peer initiated)");
                } else {
                    sendMessage(HsmsMessage.selectRsp(sessionId, msg.systemBytes, HsmsMessage.SelectStatus_AlreadyActive));
                }
                break;
            }
            case HsmsMessage.SType_SelectRsp: {
                PendingReply reply = pendingReplies.remove(msg.systemBytes);
                if (reply != null) reply.set(msg);
                break;
            }
            case HsmsMessage.SType_LinktestReq: {
                sendMessage(HsmsMessage.linktestRsp(msg.systemBytes));
                break;
            }
            case HsmsMessage.SType_LinktestRsp: {
                PendingReply reply = pendingReplies.remove(msg.systemBytes);
                if (reply != null) reply.set(msg);
                break;
            }
            case HsmsMessage.SType_SeparateReq: {
                log.info("HSMS Separate.req received -> close");
                closeQuietly();
                break;
            }
            case HsmsMessage.SType_DataMessage: {
                DataMessageListener l = dataListener;
                if (l != null) {
                    try { l.onDataMessage(msg); }
                    catch (RuntimeException e) { log.warn("dataListener error", e); }
                }
                break;
            }
            default:
                log.warn("Unhandled HSMS sType={}", msg.sType);
        }
    }

    private void linktestLoop() {
        try {
            while (state != State.CLOSED) {
                Thread.sleep(linktestIntervalMs);
                if (state != State.SELECTED) continue;
                int sb = sysBytesGen.getAndIncrement();
                PendingReply reply = registerReply(sb);
                try {
                    sendMessage(HsmsMessage.linktestReq(sb));
                    HsmsMessage rsp = reply.await(t6ReplyTimeoutMs);
                    if (rsp == null) {
                        log.warn("Linktest timeout -> close");
                        closeQuietly();
                        break;
                    }
                } catch (IOException e) {
                    log.warn("Linktest send failed -> close", e);
                    closeQuietly();
                    break;
                } finally {
                    pendingReplies.remove(sb);
                }
            }
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }

    private PendingReply registerReply(int sysBytes) {
        PendingReply reply = new PendingReply();
        pendingReplies.put(sysBytes, reply);
        return reply;
    }

    private void closeQuietly() {
        try { close(); } catch (IOException ignored) {}
    }

    @Override
    public synchronized void close() throws IOException {
        if (state == State.CLOSED) return;
        state = State.CLOSED;
        if (socket != null)              try { socket.close(); }              catch (IOException ignore) {}
        if (passiveServerSocket != null) try { passiveServerSocket.close(); } catch (IOException ignore) {}
        for (PendingReply r : pendingReplies.values()) r.set(null);
        pendingReplies.clear();
        log.info("HsmsClient closed");
    }

    private static final class PendingReply {
        private HsmsMessage result;
        private boolean done;

        synchronized void set(HsmsMessage msg) {
            if (done) return;
            this.result = msg;
            this.done = true;
            notifyAll();
        }

        synchronized HsmsMessage await(long timeoutMs) throws InterruptedException {
            long deadline = System.currentTimeMillis() + timeoutMs;
            while (!done) {
                long remain = deadline - System.currentTimeMillis();
                if (remain <= 0) return null;
                wait(remain);
            }
            return result;
        }
    }
}

package com.flowstudio.ws;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.flowstudio.engine.NodeExecutionEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.io.IOException;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * /ws/execution — clients subscribe to receive NodeExecutionEvent messages
 * (STARTED / COMPLETED / FAILED) so the UI canvas can highlight active nodes
 * in real time.
 *
 * Events are serialized to JSON via Jackson; byte[] fields (e.g. HSMS body)
 * become base64 strings — acceptable for PoC visualization.
 */
@Component
public class ExecutionWebSocketHandler extends TextWebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(ExecutionWebSocketHandler.class);

    private final Set<WebSocketSession> sessions = ConcurrentHashMap.newKeySet();
    private final ObjectMapper mapper = new ObjectMapper();

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        sessions.add(session);
        log.debug("WS connected: {} (total={})", session.getId(), sessions.size());
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        sessions.remove(session);
        log.debug("WS disconnected: {} (total={})", session.getId(), sessions.size());
    }

    @EventListener
    public void onNodeExecution(NodeExecutionEvent event) {
        if (sessions.isEmpty()) return;

        String json;
        try {
            json = mapper.writeValueAsString(event);
        } catch (Exception e) {
            log.warn("event serialize failed: graph={} node={}",
                    event.getGraphId(), event.getNodeId(), e);
            return;
        }
        TextMessage msg = new TextMessage(json);
        for (WebSocketSession s : sessions) {
            try {
                if (s.isOpen()) {
                    s.sendMessage(msg);
                }
            } catch (IOException e) {
                log.debug("WS send failed: {}", s.getId(), e);
            }
        }
    }

    /** For tests — current number of active sessions. */
    public int sessionCount() {
        return sessions.size();
    }
}

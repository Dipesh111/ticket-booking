package com.ticketbooking.booking;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;

/**
 * Tells open seat maps that something changed; the page then reloads the seats.
 * Changes go through Redis, so people connected to another copy of the app hear them too.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class SeatBroadcast extends TextWebSocketHandler {
    static final String CHANNEL = "ticketbooking:seats";
    private final StringRedisTemplate redis;
    private final SeatHolds holds;
    private final Map<String, Set<WebSocketSession>> watching = new ConcurrentHashMap<>();
    private final Map<String, WebSocketSession> sessions = new ConcurrentHashMap<>();

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void changed(BookingEvent e) {
        if (!e.freedSeats().isEmpty()) {
            holds.release(e.showId(), e.freedSeats(), e.bookingId());
        }
        redis.convertAndSend(CHANNEL, e.showId().toString());
    }

    void send(String showId) {
        for (WebSocketSession s : watching.getOrDefault(showId, Set.of())) {
            try {
                s.sendMessage(new TextMessage("{\"type\":\"SEATS_CHANGED\",\"showId\":\"" + showId + "\"}"));
            } catch (IOException | RuntimeException e) {
                log.debug("Dropped a closed seat map connection");
                forget(s.getId());
            }
        }
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        String showId;
        try {
            String path = session.getUri().getPath();
            showId = UUID.fromString(path.substring(path.lastIndexOf('/') + 1)).toString();
        } catch (RuntimeException e) {
            session.close(CloseStatus.BAD_DATA);
            return;
        }
        WebSocketSession safe = new ConcurrentWebSocketSessionDecorator(session, 5000, 64 * 1024);
        sessions.put(session.getId(), safe);
        watching.computeIfAbsent(showId, k -> ConcurrentHashMap.newKeySet()).add(safe);
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        forget(session.getId());
    }

    private void forget(String sessionId) {
        WebSocketSession s = sessions.remove(sessionId);
        if (s != null) {
            watching.values().forEach(set -> set.remove(s));
        }
    }

    @Configuration
    @EnableWebSocket
    @RequiredArgsConstructor
    static class Config implements WebSocketConfigurer {
        private final SeatBroadcast handler;

        @Override
        public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
            // Any site may listen: the message holds only a show id, and the seat map is public.
            registry.addHandler(handler, "/ws/shows/*").setAllowedOriginPatterns("*");
        }

        @Bean
        RedisMessageListenerContainer seatListener(RedisConnectionFactory factory) {
            RedisMessageListenerContainer c = new RedisMessageListenerContainer();
            c.setConnectionFactory(factory);
            c.addMessageListener((m, p) -> handler.send(new String(m.getBody(), StandardCharsets.UTF_8)), new ChannelTopic(CHANNEL));
            return c;
        }
    }
}

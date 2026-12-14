package com.ridebokking.realtime;

import com.ridebokking.security.AuthUser;
import java.security.Principal;
import java.util.Map;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;
import org.springframework.web.socket.server.support.DefaultHandshakeHandler;

/**
 * Live updates over WebSocket (STOMP).
 * Connect: ws://host:8080/ws?access_token=<JWT>  (the handshake is checked by the normal security filter).
 * Subscribe: /user/queue/{topic} for personal messages, /topic/{name} for shared ones
 * (for example /topic/bus-trip/15/location); WebSocketAuthorization decides who may subscribe. In-memory broker: fine for one server;
 * with several servers use a Redis/RabbitMQ relay.
 */
@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws")
                .setAllowedOriginPatterns("*") // access is controlled by the JWT, not by origin
                .setHandshakeHandler(new DefaultHandshakeHandler() {
                    @Override
                    protected Principal determineUser(ServerHttpRequest request, WebSocketHandler wsHandler, Map<String, Object> attributes) {
                        Authentication a = SecurityContextHolder.getContext().getAuthentication();
                        if (a != null && a.getPrincipal() instanceof AuthUser u) {
                            // user destinations are keyed by user id; roles are kept for subscription checks
                            return new WebSocketAuthorization.StompPrincipal(String.valueOf(u.id()), u);
                        }
                        return null;
                    }
                });
    }

    @Override
    public void configureClientInboundChannel(org.springframework.messaging.simp.config.ChannelRegistration registration) {
        registration.interceptors(new WebSocketAuthorization());
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/topic", "/queue");
        registry.setApplicationDestinationPrefixes("/app");
        registry.setUserDestinationPrefix("/user");
    }
}

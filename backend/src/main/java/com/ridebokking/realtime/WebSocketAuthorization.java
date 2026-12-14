package com.ridebokking.realtime;

import com.ridebokking.security.AuthUser;
import com.ridebokking.user.Role;
import java.security.Principal;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;

/**
 * Who may subscribe to what (STOMP SUBSCRIBE frames), checked on the server:
 * <ul>
 *   <li>{@code /user/queue/**}: always the caller's own queue (Spring routes it by the caller's user id).</li>
 *   <li>{@code /topic/admin/**}: Super Admin and Support Admin only (same people who may open the SOS queue).</li>
 *   <li>{@code /topic/bus-trip/{id}/location}: any signed-in user (bus position is not personal data).</li>
 *   <li>Anything else, and any SEND to the server ({@code /app/**}), is refused.</li>
 * </ul>
 * A connection without a signed-in user is refused at CONNECT.
 */
public class WebSocketAuthorization implements ChannelInterceptor {

    /** The handshake principal: user id as name (for /user destinations) plus roles for these checks. */
    public record StompPrincipal(String name, AuthUser user) implements Principal {
        @Override public String getName() { return name; }
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor acc = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (acc == null || acc.getCommand() == null) return message;
        StompCommand cmd = acc.getCommand();
        AuthUser user = acc.getUser() instanceof StompPrincipal p ? p.user() : null;
        switch (cmd) {
            case CONNECT -> { if (user == null) throw new MessageDeliveryException("Sign in required"); }
            case SUBSCRIBE -> { if (!maySubscribe(user, acc.getDestination())) throw new MessageDeliveryException("Not allowed"); }
            case SEND -> throw new MessageDeliveryException("Not allowed");
            default -> { }
        }
        return message;
    }

    static boolean maySubscribe(AuthUser user, String destination) {
        if (user == null || destination == null || destination.contains("..")) return false;
        if (destination.startsWith("/user/queue/")) return true;
        if (destination.startsWith("/topic/admin/")) {
            return user.has(Role.SUPER_ADMIN) || user.has(Role.SUPPORT_ADMIN);
        }
        return destination.matches("/topic/bus-trip/\\d+/location");
    }
}

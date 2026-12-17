package com.ridebokking.notification;

import com.ridebokking.user.User;
import java.util.Map;

/** One delivery channel (PUSH, SMS, EMAIL). A real provider is added by implementing this. */
public interface ChannelSender {
    String channel();

    String providerName();

    /** Sends the message. Throws an exception when delivery fails (status becomes FAILED). */
    void send(User user, String title, String body);

    /**
     * Sends with extra data for the app (push only: for example type=RIDE_OFFER so a locked driver phone rings and
     * opens the request). Channels without data support send the plain message.
     */
    default void send(User user, String title, String body, Map<String, String> data) {
        send(user, title, body);
    }
}

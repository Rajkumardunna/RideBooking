package com.ridebokking.notification;

import com.ridebokking.user.User;

/** One delivery channel (PUSH, SMS, EMAIL). A real provider is added by implementing this. */
public interface ChannelSender {
    String channel();

    String providerName();

    /** Sends the message. Throws an exception when delivery fails (status becomes FAILED). */
    void send(User user, String title, String body);
}

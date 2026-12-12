package com.ridebokking.notification;

import com.ridebokking.user.User;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * TESTING ONLY. These senders do NOT deliver SMS, email or push messages. They write the
 * message to the server log, and the provider is saved as "LOG_TEST" so nobody mistakes it
 * for real delivery. Real providers (SMS gateway, SMTP, Firebase) need accounts and keys:
 * see docs/16_Known_Issues.md.
 */
@Configuration
public class LogSenders {

    private static final Logger log = LoggerFactory.getLogger("NOTIFY-TEST");

    private static ChannelSender logSender(String channel) {
        return new ChannelSender() {
            public String channel() { return channel; }
            public String providerName() { return "LOG_TEST"; }
            public void send(User user, String title, String body) {
                log.info("[{} not really sent - testing] to user {} ({}): {} | {}", channel, user.getId(), mask(user.getPhone()), title, body);
            }
        };
    }

    private static String mask(String phone) {
        return phone == null || phone.length() < 4 ? "****" : "******" + phone.substring(phone.length() - 4);
    }

    @Bean
    @ConditionalOnProperty(name = "rb.notify.sms", havingValue = "LOG", matchIfMissing = true)
    public ChannelSender logSmsSender() { return logSender("SMS"); }

    @Bean
    @ConditionalOnProperty(name = "rb.notify.email", havingValue = "LOG", matchIfMissing = true)
    public ChannelSender logEmailSender() { return logSender("EMAIL"); }

    @Bean
    @ConditionalOnProperty(name = "rb.notify.push", havingValue = "LOG", matchIfMissing = true)
    public ChannelSender logPushSender() { return logSender("PUSH"); }
}

package com.ridebokking.realtime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;

/**
 * Other modules call this to push live updates. It never throws: a live-update problem must not
 * break a booking or ride. Apps also poll the REST APIs, so a missed message is not lost data.
 *
 * Examples:
 *   publishToUser(customerId, "ride", Map.of("rideId", 7, "status", "ARRIVING"))   -> /user/queue/ride
 *   publishToTopic("bus-trip/15/location", Map.of("lat", 17.4, "lng", 78.5))        -> /topic/bus-trip/15/location
 */
@Service
public class RealtimePublisher {

    private static final Logger log = LoggerFactory.getLogger(RealtimePublisher.class);

    private final SimpMessagingTemplate template;

    public RealtimePublisher(SimpMessagingTemplate template) {
        this.template = template;
    }

    public void publishToUser(Long userId, String topic, Object payload) {
        try {
            template.convertAndSendToUser(String.valueOf(userId), "/queue/" + clean(topic), payload);
        } catch (RuntimeException e) {
            log.warn("Live update to user {} topic {} failed: {}", userId, topic, e.getMessage());
        }
    }

    public void publishToTopic(String topic, Object payload) {
        try {
            template.convertAndSend("/topic/" + clean(topic), payload);
        } catch (RuntimeException e) {
            log.warn("Live update to topic {} failed: {}", topic, e.getMessage());
        }
    }

    private static String clean(String topic) {
        String t = topic == null ? "" : topic.trim();
        while (t.startsWith("/")) t = t.substring(1);
        if (!t.matches("[A-Za-z0-9_\\-/.]{1,120}")) throw new IllegalArgumentException("Bad topic " + topic);
        return t;
    }
}

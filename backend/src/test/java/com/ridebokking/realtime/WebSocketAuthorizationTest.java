package com.ridebokking.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.ridebokking.security.AuthUser;
import com.ridebokking.user.Role;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class WebSocketAuthorizationTest {

    static AuthUser user(Role... roles) { return new AuthUser(7L, Set.of(roles), UUID.randomUUID()); }

    @Test
    void subscriptionsAreCheckedByRole() {
        AuthUser customer = user(Role.CUSTOMER);
        AuthUser support = user(Role.SUPPORT_ADMIN);
        assertThat(WebSocketAuthorization.maySubscribe(customer, "/user/queue/ride")).isTrue();
        assertThat(WebSocketAuthorization.maySubscribe(customer, "/topic/bus-trip/15/location")).isTrue();
        assertThat(WebSocketAuthorization.maySubscribe(customer, "/topic/admin/sos")).isFalse();
        assertThat(WebSocketAuthorization.maySubscribe(support, "/topic/admin/sos")).isTrue();
        assertThat(WebSocketAuthorization.maySubscribe(user(Role.CITY_ADMIN), "/topic/admin/sos")).isFalse();
        assertThat(WebSocketAuthorization.maySubscribe(customer, "/topic/ride/99")).isFalse();
        assertThat(WebSocketAuthorization.maySubscribe(customer, "/topic/bus-trip/../admin/sos")).isFalse();
        assertThat(WebSocketAuthorization.maySubscribe(null, "/user/queue/ride")).isFalse();
    }
}

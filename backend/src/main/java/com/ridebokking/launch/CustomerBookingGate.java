package com.ridebokking.launch;

import com.ridebokking.common.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * "Customer booking" off (Admin > Launch offer): the server refuses NEW searches and bookings, also from an old app.
 * What a customer already has goes on as before: paying, tickets, cancelling, refunds, tracking.
 */
@Configuration
public class CustomerBookingGate implements WebMvcConfigurer {

    private final LaunchOffers offers;

    public CustomerBookingGate(LaunchOffers offers) { this.offers = offers; }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest req, HttpServletResponse res, Object handler) {
                if ("POST".equals(req.getMethod()) && !offers.customerBooking()) {
                    throw new ApiException(HttpStatus.FORBIDDEN, "CUSTOMER_BOOKING_OFF", offers.closedMessage(req.getHeader("Accept-Language")));
                }
                return true;
            }
        }).addPathPatterns("/api/bus/search", "/api/bus/trips/*/lock", "/api/bus/bookings/quote", "/api/bus/bookings",
                "/api/bus/trips/*/waitlist", "/api/bus/resale/*/buy", "/api/localride/estimate", "/api/localride/rides",
                "/api/friendlyride/trips/*/requests");
    }
}

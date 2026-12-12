package com.ridebokking.driver;

/** Other modules (LocalRide) get every driver location update, e.g. to record the ride path. */
public interface DriverLocationListener {
    void onLocation(Long driverUserId, double lat, double lng);
}

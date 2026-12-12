package com.ridebokking.common;

/** Distance on the earth's surface (haversine formula). Straight-line distance, not road distance. */
public final class GeoUtils {
    private static final double EARTH_RADIUS_KM = 6371.0088;

    private GeoUtils() {}

    public static double distanceKm(double lat1, double lng1, double lat2, double lng2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLng = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        return 2 * EARTH_RADIUS_KM * Math.asin(Math.sqrt(a));
    }

    /**
     * Rough road distance estimate from straight-line distance, used only until a Maps provider
     * is configured. The factor (default 1.3) is an Admin setting.
     */
    public static double estimatedRoadKm(double straightKm, double roadFactor) {
        return straightKm * roadFactor;
    }
}

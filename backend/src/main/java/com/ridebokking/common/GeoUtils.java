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
     * True when the point is inside India's bounding box (with a small margin). RideBooking serves India only,
     * so a place outside it is a typing mistake (for example latitude 0, longitude 20).
     */
    public static boolean inIndia(Double lat, Double lng) {
        return lat != null && lng != null && lat >= 6.0 && lat <= 37.6 && lng >= 68.0 && lng <= 97.5;
    }

    /**
     * Rough road distance estimate from straight-line distance, used only until a Maps provider
     * is configured. The factor (default 1.3) is an Admin setting.
     */
    public static double estimatedRoadKm(double straightKm, double roadFactor) {
        return straightKm * roadFactor;
    }
}

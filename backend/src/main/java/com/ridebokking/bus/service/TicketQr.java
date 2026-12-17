package com.ridebokking.bus.service;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Map;
import javax.imageio.ImageIO;

/**
 * Makes the e-ticket QR image. A seat ticket QR holds "RBT:" + a random token (or the ticket page link /t/token);
 * the booking QR (all seats of one booking) holds "RBB:" + a random token (or the link /b/token). No personal data.
 */
public final class TicketQr {
    public static final String PREFIX = "RBT:";
    public static final String BOOKING_PREFIX = "RBB:";

    /** What a scanned code points to: one seat ticket or a whole booking. */
    public enum Kind { SEAT, BOOKING }

    public record Scanned(Kind kind, String token) {}

    private TicketQr() {}

    public static String content(String token) { return PREFIX + token; }

    /** QR text for a ticket: a link to the public ticket page when the customer site URL is set, otherwise "RBT:" + token. */
    public static String content(String token, String customerWebUrl) {
        if (token == null) return null;
        if (customerWebUrl == null || customerWebUrl.isBlank()) return content(token);
        String base = customerWebUrl.trim();
        while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        return base + "/t/" + token;
    }

    /** QR text for a whole booking: link to the booking ticket page (/b/token) when the customer site URL is set, otherwise "RBB:" + token. */
    public static String bookingContent(String token, String customerWebUrl) {
        if (token == null) return null;
        if (customerWebUrl == null || customerWebUrl.isBlank()) return BOOKING_PREFIX + token;
        String base = customerWebUrl.trim();
        while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        return base + "/b/" + token;
    }

    /**
     * Reads a scanned or typed code. Booking codes: "RBB:token", ".../b/token", ".../api/public/booking-tickets/token...".
     * Everything else is read as a seat ticket (see {@link #tokenFrom}). Scanners that add "RBT:" in front of a booking code are tolerated.
     */
    public static Scanned parse(String scanned) {
        if (scanned == null) return new Scanned(Kind.SEAT, null);
        String s = scanned.trim();
        if (s.regionMatches(true, 0, PREFIX, 0, PREFIX.length())) {
            String rest = s.substring(PREFIX.length()).trim();
            if (rest.regionMatches(true, 0, BOOKING_PREFIX, 0, BOOKING_PREFIX.length()) || rest.contains("/b/") || rest.contains("/api/public/booking-tickets/")) s = rest;
        }
        if (s.regionMatches(true, 0, BOOKING_PREFIX, 0, BOOKING_PREFIX.length())) return new Scanned(Kind.BOOKING, s.substring(BOOKING_PREFIX.length()).trim());
        for (String marker : new String[] {"/api/public/booking-tickets/", "/b/"}) {
            int i = s.lastIndexOf(marker);
            if (i >= 0 && !s.contains("/t/") && !s.contains("/api/public/tickets/")) return new Scanned(Kind.BOOKING, cut(s.substring(i + marker.length())));
        }
        return new Scanned(Kind.SEAT, tokenFrom(s));
    }

    private static String cut(String rest) {
        int end = rest.length();
        for (char c : new char[] {'/', '?', '#'}) { int j = rest.indexOf(c); if (j >= 0 && j < end) end = j; }
        return rest.substring(0, end);
    }

    public static String tokenFrom(String scanned) {
        if (scanned == null) return null;
        String s = scanned.trim();
        if (s.startsWith(PREFIX)) s = s.substring(PREFIX.length()).trim();
        // A ticket link such as https://site/t/<token> or .../api/public/tickets/<token>/ticket.pdf
        for (String marker : new String[] {"/t/", "/api/public/tickets/"}) {
            int i = s.lastIndexOf(marker);
            if (i >= 0) {
                String rest = s.substring(i + marker.length());
                int end = rest.length();
                for (char c : new char[] {'/', '?', '#'}) { int j = rest.indexOf(c); if (j >= 0 && j < end) end = j; }
                return rest.substring(0, end);
            }
        }
        return s;
    }

    public static byte[] png(String text, int size) {
        try {
            BitMatrix m = new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size,
                    Map.of(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M, EncodeHintType.MARGIN, 2));
            BufferedImage img = new BufferedImage(m.getWidth(), m.getHeight(), BufferedImage.TYPE_INT_RGB);
            for (int x = 0; x < m.getWidth(); x++) {
                for (int y = 0; y < m.getHeight(); y++) img.setRGB(x, y, m.get(x, y) ? 0x000000 : 0xFFFFFF);
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(img, "png", out);
            return out.toByteArray();
        } catch (WriterException | IOException e) {
            throw new IllegalStateException("QR generation failed", e);
        }
    }
}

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

/** Makes the e-ticket QR image. The QR holds only "RBT:" + a random token (no personal data). */
public final class TicketQr {
    public static final String PREFIX = "RBT:";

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

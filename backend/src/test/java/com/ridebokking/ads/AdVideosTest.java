package com.ridebokking.ads;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import org.junit.jupiter.api.Test;

/** MP4 length reading and YouTube link checks (no database). */
class AdVideosTest {

    /** A tiny MP4: ftyp box + moov box with a movie header (mvhd) giving the length; filler adds bytes. */
    static byte[] mp4(double seconds, int filler, boolean version1) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteBuffer ftyp = ByteBuffer.allocate(16).putInt(16).put("ftyp".getBytes()).put("isom".getBytes()).putInt(0x200);
        out.writeBytes(ftyp.array());
        if (filler > 0) {
            ByteBuffer free = ByteBuffer.allocate(8 + filler).putInt(8 + filler).put("free".getBytes());
            out.writeBytes(free.array());
        }
        int timescale = 1000;
        long duration = Math.round(seconds * timescale);
        int mvhdBody = version1 ? 4 + 8 + 8 + 4 + 8 + 80 : 4 + 4 + 4 + 4 + 4 + 80;
        ByteBuffer mvhd = ByteBuffer.allocate(8 + mvhdBody).putInt(8 + mvhdBody).put("mvhd".getBytes());
        if (version1) mvhd.putInt(0x01000000).putLong(0).putLong(0).putInt(timescale).putLong(duration);
        else mvhd.putInt(0).putInt(0).putInt(0).putInt(timescale).putInt((int) duration);
        ByteBuffer moov = ByteBuffer.allocate(8 + mvhd.capacity()).putInt(8 + mvhd.capacity()).put("moov".getBytes()).put(mvhd.array());
        out.writeBytes(moov.array());
        return out.toByteArray();
    }

    @Test
    void readsLengthOfMp4Files() {
        assertThat(AdVideos.isMp4(mp4(10, 0, false))).isTrue();
        assertThat(AdVideos.durationSeconds(mp4(10, 0, false))).isEqualTo(10.0);
        assertThat(AdVideos.durationSeconds(mp4(12.5, 5000, true))).isEqualTo(12.5);
        assertThat(AdVideos.isMp4("hello world, not a video".getBytes())).isFalse();
        // ftyp but no moov (cut file) -> unknown length
        byte[] cut = java.util.Arrays.copyOf(mp4(5, 0, false), 16);
        assertThat(AdVideos.durationSeconds(cut)).isNull();
    }

    @Test
    void knowsYouTubeLinks() {
        assertThat(AdVideos.youtubeId("https://www.youtube.com/watch?v=dQw4w9WgXcQ")).isEqualTo("dQw4w9WgXcQ");
        assertThat(AdVideos.youtubeId("https://youtu.be/dQw4w9WgXcQ?si=abc")).isEqualTo("dQw4w9WgXcQ");
        assertThat(AdVideos.youtubeId("https://m.youtube.com/watch?feature=share&v=dQw4w9WgXcQ")).isEqualTo("dQw4w9WgXcQ");
        assertThat(AdVideos.youtubeId("https://youtube.com/shorts/dQw4w9WgXcQ")).isEqualTo("dQw4w9WgXcQ");
        assertThat(AdVideos.youtubeId("https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ")).isEqualTo("dQw4w9WgXcQ");
        assertThat(AdVideos.youtubeId("https://evil.com/watch?v=dQw4w9WgXcQ")).isNull();
        assertThat(AdVideos.youtubeId("https://www.youtube.com/watch?v=short")).isNull();
        assertThat(AdVideos.type("/api/public/ad-videos/0123456789abcdef0123456789abcdef.mp4")).isEqualTo("FILE");
        assertThat(AdVideos.type("https://youtu.be/dQw4w9WgXcQ")).isEqualTo("YOUTUBE");
        assertThat(AdVideos.type(null)).isNull();
    }
}

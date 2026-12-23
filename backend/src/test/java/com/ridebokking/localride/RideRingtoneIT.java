package com.ridebokking.localride;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ridebokking.IntegrationTestBase;
import com.ridebokking.testdata.TestAccounts;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

/** Super Admin uploads an own driver ringtone, chooses it for all drivers and deletes it. */
class RideRingtoneIT extends IntegrationTestBase {

    @Autowired RideRingtones ringtones;

    private ResultActions upload(String token, String name, byte[] data) throws Exception {
        return mvc.perform(multipart("/api/admin/ringtones").file(new MockMultipartFile("file", "x.mp3", "audio/mpeg", data))
                .param("name", name).header("Authorization", "Bearer " + token));
    }

    @Test
    void uploadChooseAndDelete() throws Exception {
        String sa = login(TestAccounts.SUPER_ADMIN);
        String city = login(TestAccounts.CITY_ADMIN_HYD);
        byte[] mp3 = new byte[500];
        System.arraycopy("ID3".getBytes(), 0, mp3, 0, 3);

        get("/api/admin/ringtones", sa).andExpect(status().isOk()).andExpect(jsonPath("$.current").value("OLD_PHONE_BELL"))
                .andExpect(jsonPath("$.items[0].name").value("Old Phone Bell")).andExpect(jsonPath("$.items[1].name").value("Digital Ring"));
        get("/api/admin/ringtones", city).andExpect(status().isForbidden());
        upload(city, "Nissy ring", mp3).andExpect(status().isForbidden());
        upload(sa, "Nissy ring", "not a sound at all".getBytes()).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("FILE_TYPE_NOT_ALLOWED"));
        upload(sa, "  ", mp3).andExpect(status().isBadRequest());
        byte[] big = new byte[2 * 1024 * 1024 + 1];
        System.arraycopy(mp3, 0, big, 0, 3);
        upload(sa, "Big", big).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("FILE_TOO_LARGE"));

        ResultActions done = upload(sa, "Nissy ring", mp3).andExpect(status().isOk());
        String tone = read(done, "$.items[3].tone");
        String url = read(done, "$.items[3].url");
        long id = readLong(done, "$.items[3].id");
        assertThat(url).matches("/api/public/ringtones/[a-f0-9]{32}\\.mp3");
        get(url, null).andExpect(status().isOk()).andExpect(content().contentType("audio/mpeg")).andExpect(content().bytes(mp3));
        get("/api/public/ringtones/none.mp3", null).andExpect(status().isNotFound());

        try {
            putJson("/api/admin/ringtones/current", sa, Map.of("tone", "CUSTOM_999999", "reason", "IT")).andExpect(status().isNotFound());
            putJson("/api/admin/ringtones/current", sa, Map.of("tone", tone, "reason", "IT")).andExpect(status().isOk())
                    .andExpect(jsonPath("$.current").value(tone));
            assertThat(ringtones.current()).containsEntry("tone", tone).containsEntry("url", url);
            assertThat(ringtones.channel()).isEqualTo("ride_offers_old_phone_bell_alarm");
            deleteJson("/api/admin/ringtones/" + id, sa, null).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("RINGTONE_IN_USE"));
        } finally {
            putJson("/api/admin/ringtones/current", sa, Map.of("tone", "OLD_PHONE_BELL", "reason", "IT restore")).andExpect(status().isOk());
        }
        assertThat(ringtones.current()).containsEntry("tone", "OLD_PHONE_BELL").doesNotContainKey("url");
        deleteJson("/api/admin/ringtones/" + id, sa, null).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(3));
        get(url, null).andExpect(status().isNotFound());
    }

    @Test
    void fileTypeComesFromTheFirstBytes() {
        assertThat(RideRingtones.detect("OggS00000000".getBytes())).isEqualTo(".ogg");
        assertThat(RideRingtones.detect("RIFF0000WAVEfmt".getBytes())).isEqualTo(".wav");
        assertThat(RideRingtones.detect("0000ftypM4A 0000".getBytes())).isEqualTo(".m4a");
        byte[] raw = new byte[20];
        raw[0] = (byte) 0xFF;
        raw[1] = (byte) 0xFB;
        assertThat(RideRingtones.detect(raw)).isEqualTo(".mp3");
        assertThat(RideRingtones.detect("<html><body></body>".getBytes())).isNull();
    }
}

package com.ridebokking.translate;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ChatTranslatorTest {

    @Test
    void quickRepliesMapByRole() {
        assertThat(ChatTranslator.quickReply("DRIVER", "मैं आ रहा हूँ", "en")).isEqualTo("I am on the way");
        assertThat(ChatTranslator.quickReply("CUSTOMER", "मैं आ रहा हूँ", "en")).isEqualTo("I am coming");
        assertThat(ChatTranslator.quickReply("CUSTOMER", " Please wait 2 minutes ", "te")).isEqualTo("దయచేసి 2 నిమిషాలు ఆగండి");
        assertThat(ChatTranslator.quickReply("CUSTOMER", "Hello", "te")).isNull();
    }

    @Test
    void scriptCheckAvoidsNeedlessCalls() {
        assertThat(ChatTranslator.alreadyIn("సరే, 2 నిమిషాలు", "te")).isTrue();
        assertThat(ChatTranslator.alreadyIn("ok", "te")).isFalse();
        assertThat(ChatTranslator.alreadyIn("ठीक है", "hi")).isTrue();
        assertThat(ChatTranslator.alreadyIn("Near the gate", "en")).isTrue();
        assertThat(ChatTranslator.alreadyIn("గేట్ దగ్గర", "en")).isFalse();
        assertThat(ChatTranslator.lang("TE")).isEqualTo("te");
        assertThat(ChatTranslator.lang("ta")).isEqualTo("en");
    }
}

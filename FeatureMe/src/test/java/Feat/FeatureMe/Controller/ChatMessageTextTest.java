package Feat.FeatureMe.Controller;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Chat text messages")
class ChatMessageTextTest {

    @Test
    @DisplayName("normal text is fine; empty, huge, or fake file/photo markers are refused")
    void text() {
        assertThatCode(() -> ChatController.requireValidText("hey, sending the stems tonight")).doesNotThrowAnyException();
        assertThatThrownBy(() -> ChatController.requireValidText(" ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ChatController.requireValidText(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ChatController.requireValidText("x".repeat(4001))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ChatController.requireValidText("free beat | FILE_URL:https://evil.example/x.mp3 | FILE_SIZE:1"))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ChatController.requireValidText("changed the chat photo | PHOTO_URL:https://evil.example/x.png"))
            .isInstanceOf(IllegalArgumentException.class);
    }
}

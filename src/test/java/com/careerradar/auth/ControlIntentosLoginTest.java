package com.careerradar.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

import com.careerradar.servicio.DemasiadosIntentos;

class ControlIntentosLoginTest {

    private Instant ahora = Instant.parse("2026-12-29T10:00:00Z");

    private final ControlIntentosLogin control = new ControlIntentosLogin(new Clock() {
        @Override
        public Instant instant() {
            return ahora;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    });

    private void fallar(int veces, String usuario, String ip) {
        for (int i = 0; i < veces; i++) {
            control.empezar(usuario, ip);
        }
    }

    @Test
    void locksTheUsernameFromAnyAddressAndSaysHowLong() {
        for (int i = 0; i < 5; i++) {
            control.empezar("samuel", "10.0.0." + i);
        }
        ahora = ahora.plus(Duration.ofMinutes(5));
        assertThatThrownBy(() -> control.empezar("samuel", "10.0.0.99")).isInstanceOf(DemasiadosIntentos.class)
                .hasMessageContaining("10 minutos");
        assertThatCode(() -> control.empezar("ana", "10.0.0.99")).doesNotThrowAnyException();

        ahora = ahora.plus(Duration.ofMinutes(10));
        assertThatCode(() -> control.empezar("samuel", "10.0.0.99")).doesNotThrowAnyException();
    }

    @Test
    void locksTheAddressWhateverTheUsername() {
        for (int i = 0; i < 5; i++) {
            control.empezar("usuario-" + i, "10.0.0.1");
        }
        assertThatThrownBy(() -> control.empezar("samuel", "10.0.0.1")).isInstanceOf(DemasiadosIntentos.class);
        assertThatCode(() -> control.empezar("samuel", "10.0.0.2")).doesNotThrowAnyException();
    }

    @Test
    void oldFailuresDoNotCount() {
        fallar(4, "samuel", "10.0.0.1");
        ahora = ahora.plus(Duration.ofMinutes(15));
        fallar(4, "samuel", "10.0.0.1");
        assertThatCode(() -> control.empezar("samuel", "10.0.0.1")).doesNotThrowAnyException();
    }

    @Test
    void signingInClearsTheUserButNotTheFailuresOfTheAddress() {
        fallar(4, "samuel", "10.0.0.1");
        control.empezar("samuel", "10.0.0.1");
        control.acierto("samuel", "10.0.0.1");
        assertThatCode(() -> fallar(4, "samuel", "10.0.0.2")).doesNotThrowAnyException();

        // Otherwise someone with their own account could sign in now and then to keep guessing another one.
        control.empezar("ana", "10.0.0.1");
        assertThatThrownBy(() -> control.empezar("ana", "10.0.0.1")).isInstanceOf(DemasiadosIntentos.class);
    }

    @Test
    void wrongTokensLockTheAddressAndKeepingAtItDoesNotExtendTheLock() {
        for (int i = 0; i < 5; i++) {
            control.falloDeToken("10.0.0.1");
        }
        ahora = ahora.plus(Duration.ofMinutes(14));
        control.falloDeToken("10.0.0.1");
        assertThatThrownBy(() -> control.empezar("samuel", "10.0.0.1")).hasMessageContaining("1 minuto");
        ahora = ahora.plus(Duration.ofMinutes(1));
        assertThatCode(() -> control.empezar("samuel", "10.0.0.1")).doesNotThrowAnyException();
        assertThat(ControlIntentosLogin.MAX_FALLOS).isEqualTo(5);
    }
}

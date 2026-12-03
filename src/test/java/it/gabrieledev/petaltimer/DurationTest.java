package it.gabrieledev.petaltimer;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DurationTest {

    @Test
    void parsesEveryUnit() {
        assertEquals(30 * 20, PetalTimer.ticks("30s"));
        assertEquals(10 * 60 * 20, PetalTimer.ticks("10m"));
        assertEquals(2 * 3600 * 20, PetalTimer.ticks("2h"));
        assertEquals(7L * 86400 * 20, PetalTimer.ticks("7d"));
        assertEquals(60 * 20, PetalTimer.ticks("1M"));
    }

    @Test
    void rejectsGarbage() {
        assertThrows(IllegalArgumentException.class, () -> PetalTimer.ticks("10"));
        assertThrows(IllegalArgumentException.class, () -> PetalTimer.ticks("1w"));
        assertThrows(IllegalArgumentException.class, () -> PetalTimer.ticks("-5s"));
        assertThrows(IllegalArgumentException.class, () -> PetalTimer.ticks("3s"));
    }
}

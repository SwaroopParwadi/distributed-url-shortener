package com.urlshortener.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class Base62EncoderTest {

    @Test
    void shouldEncodeZero() {
        assertEquals("0", Base62Encoder.encode(0));
    }

    @Test
    void shouldEncodeSingleDigitNumbers() {

        assertEquals("1", Base62Encoder.encode(1));
        assertEquals("A", Base62Encoder.encode(10));
        assertEquals("Z", Base62Encoder.encode(35));
        assertEquals("a", Base62Encoder.encode(36));
        assertEquals("z", Base62Encoder.encode(61));
    }

    @Test
    void shouldEncodeNumberGreaterThanBase() {
        assertEquals("10", Base62Encoder.encode(62));
    }

    @Test
    void shouldEncodeOneMillion() {
        assertEquals("4C92", Base62Encoder.encode(1000000));
    }

    @Test
    void shouldDecodeBase62() {
        assertEquals(1000000L, Base62Encoder.decode("4C92"));
    }

    @Test
    void shouldSupportRoundTripConversion() {

        long[] numbers = {
            0L,
            1L,
            61L,
            62L,
            3844L,
            1000000L,
            999999999L,
            Long.MAX_VALUE
        };

        for (long number : numbers) {

            String encoded = Base62Encoder.encode(number);

            long decoded = Base62Encoder.decode(encoded);

            assertEquals(number, decoded);
        }
    }

    @Test
    void shouldRejectNegativeNumber() {

        assertThrows(
            IllegalArgumentException.class,
            () -> Base62Encoder.encode(-1)
        );
    }

    @Test
    void shouldRejectInvalidCharacters() {

        assertThrows(
            IllegalArgumentException.class,
            () -> Base62Encoder.decode("abc@123")
        );
    }

    @Test
    void shouldRejectEmptyCode() {

        assertThrows(
            IllegalArgumentException.class,
            () -> Base62Encoder.decode("")
        );
    }

    @Test
    void shouldRejectOverflow() {

        assertThrows(
            IllegalArgumentException.class,
            () -> Base62Encoder.decode("zzzzzzzzzzzzzzzz")
        );
    }
}
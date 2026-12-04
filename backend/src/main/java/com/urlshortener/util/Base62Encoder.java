package com.urlshortener.util;

public final class Base62Encoder {

    private static final String ALPHABET =
            "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";

    private static final int BASE = 62;

    private Base62Encoder() {
    }

    public static String encode(long number) {

        if (number < 0) {
            throw new IllegalArgumentException(
                    "Number cannot be negative"
            );
        }

        if (number == 0) {
            return "0";
        }

        StringBuilder encoded = new StringBuilder();

        while (number > 0) {

            int remainder = (int) (number % BASE);

            encoded.append(ALPHABET.charAt(remainder));

            number /= BASE;
        }

        return encoded.reverse().toString();
    }

    public static long decode(String encoded) {

        if (encoded == null || encoded.isEmpty()) {
            throw new IllegalArgumentException(
                    "Base62 code cannot be empty"
            );
        }

        long result = 0;

        for (char character : encoded.toCharArray()) {

            int value = ALPHABET.indexOf(character);

            if (value < 0) {
                throw new IllegalArgumentException(
                        "Invalid Base62 character"
                );
            }

            try {

                result = Math.addExact(
                        Math.multiplyExact(result, BASE),
                        value
                );

            } catch (ArithmeticException exception) {

                throw new IllegalArgumentException(
                        "Base62 value exceeds the supported range",
                        exception
                );
            }
        }

        return result;
    }
}
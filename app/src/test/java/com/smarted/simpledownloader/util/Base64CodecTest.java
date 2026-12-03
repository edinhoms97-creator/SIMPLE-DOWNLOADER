package com.smarted.simpledownloader.util;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.util.Random;

/** Testes do Base64 em Java puro (util.Base64Codec). */
public class Base64CodecTest {

    private static final Charset UTF8 = Charset.forName("UTF-8");

    @Test
    public void knownVectors() {
        assertEquals("", Base64Codec.encode(new byte[0]));
        assertEquals("TWFu", Base64Codec.encode("Man".getBytes(UTF8)));
        assertEquals("TWE=", Base64Codec.encode("Ma".getBytes(UTF8)));
        assertEquals("TQ==", Base64Codec.encode("M".getBytes(UTF8)));
        assertEquals("aGVsbG8=", Base64Codec.encode("hello".getBytes(UTF8)));
        assertArrayEquals("hello".getBytes(UTF8), Base64Codec.decode("aGVsbG8="));
        assertArrayEquals("M".getBytes(UTF8), Base64Codec.decode("TQ=="));
        assertArrayEquals(new byte[0], Base64Codec.decode(""));
    }

    @Test
    public void roundTripForEveryLength() {
        Random random = new Random(42L);
        for (int length = 0; length <= 200; length++) {
            byte[] data = new byte[length];
            random.nextBytes(data);
            String encoded = Base64Codec.encode(data);
            assertEquals("sem quebras de linha", -1, encoded.indexOf('\n'));
            assertEquals("comprimento multiplo de 4", 0, encoded.length() % 4);
            assertArrayEquals("tamanho " + length, data, Base64Codec.decode(encoded));
        }
    }

    @Test
    public void decodeIgnoresLineBreaksAndSpaces() {
        String encoded = Base64Codec.encode("um texto um pouco maior para quebrar em linhas".getBytes(UTF8));
        StringBuilder wrapped = new StringBuilder();
        for (int i = 0; i < encoded.length(); i += 20) {
            wrapped.append(encoded, i, Math.min(i + 20, encoded.length())).append("\r\n");
        }
        assertArrayEquals("um texto um pouco maior para quebrar em linhas".getBytes(UTF8),
                Base64Codec.decode(wrapped.toString()));
    }

    @Test
    public void binaryWithAllByteValues() {
        byte[] data = new byte[256];
        for (int i = 0; i < 256; i++) {
            data[i] = (byte) i;
        }
        assertArrayEquals(data, Base64Codec.decode(Base64Codec.encode(data)));
    }

    @Test
    public void largePayload() {
        byte[] data = new byte[1024 * 1024];
        new Random(7L).nextBytes(data);
        ByteArrayOutputStream copy = new ByteArrayOutputStream();
        copy.write(data, 0, data.length);
        assertArrayEquals(copy.toByteArray(), Base64Codec.decode(Base64Codec.encode(data)));
    }

    @Test
    public void invalidCharacterIsRejected() {
        try {
            Base64Codec.decode("abc$");
            fail("deveria falhar");
        } catch (IllegalArgumentException expected) {
            // ok
        }
        try {
            Base64Codec.decode(null);
            fail("deveria falhar");
        } catch (IllegalArgumentException expected) {
            // ok
        }
    }
}

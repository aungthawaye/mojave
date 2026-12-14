package org.mojave.core.wallet.engine.tigerbeetle.support;

import com.tigerbeetle.UInt128;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;

public final class UserData {

    private UserData() { }

    public static byte[] fingerprint(final String... fields) {

        try {

            final var digest = MessageDigest.getInstance("SHA-256");

            for (final var field : fields) {

                final var bytes = field == null ? null : field.getBytes(StandardCharsets.UTF_8);
                final var length = bytes == null ? -1 : bytes.length;

                digest.update(ByteBuffer.allocate(Integer.BYTES).putInt(length).array());

                if (bytes != null) {
                    digest.update(bytes);
                }
            }

            return Arrays.copyOf(digest.digest(), UInt128.SIZE);
        } catch (final NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable.", exception);
        }
    }
}

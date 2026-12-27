package com.pennypilot.util;

import java.io.*;
import java.security.*;
import java.util.HexFormat;

/** Length-prefixed fields avoid ambiguity; null and empty values remain distinct. */
public final class RequestFingerprint {
    private RequestFingerprint() {}
    public static String of(Object... values) {
        try {
            var bytes = new ByteArrayOutputStream();
            var out = new DataOutputStream(bytes);
            for (Object value : values) {
                out.writeBoolean(value != null);
                if (value != null) out.writeUTF(value.toString());
            }
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes.toByteArray()));
        } catch (IOException | NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}

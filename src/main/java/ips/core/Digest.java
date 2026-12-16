package ips.core;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** Incremental SHA-256 over raw numeric bits; used to prove bit-identical replays. */
public final class Digest {
    private final MessageDigest md;
    private final byte[] buf = new byte[8];

    public Digest() {
        try {
            md = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public Digest add(long v) {
        for (int i = 0; i < 8; i++) buf[i] = (byte) (v >>> (56 - 8 * i));
        md.update(buf);
        return this;
    }

    public Digest add(double v) { return add(Double.doubleToLongBits(v)); }

    public Digest add(int v) { return add((long) v); }

    public String hex() {
        StringBuilder sb = new StringBuilder();
        for (byte b : md.digest()) sb.append(String.format("%02x", b & 0xff));
        return sb.toString();
    }
}

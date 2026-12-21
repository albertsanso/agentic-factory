package dev.asf.platform.kernel;

import java.util.Arrays;

/**
 * A Git patch, byte for byte as Git wrote it: the files in it may be in any encoding, so it is never decoded on its way.
 * Equal by content. {@link #toString} gives the size only, so that no patch reaches a log.
 */
public final class Patch {

    private final byte[] bytes;

    private Patch(byte[] bytes) {
        this.bytes = bytes;
    }

    public static Patch of(byte[] bytes) {
        return new Patch(bytes.clone());
    }

    /** A copy. */
    public byte[] bytes() {
        return bytes.clone();
    }

    public int size() {
        return bytes.length;
    }

    /** True if it holds nothing but ASCII white space. */
    public boolean isBlank() {
        for (var b : bytes) {
            if (b != ' ' && b != '\t' && b != '\n' && b != '\r' && b != '\f' && b != 11) {
                return false;
            }
        }
        return true;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Patch patch && Arrays.equals(bytes, patch.bytes);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(bytes);
    }

    @Override
    public String toString() {
        return "Patch[" + bytes.length + " bytes]";
    }
}

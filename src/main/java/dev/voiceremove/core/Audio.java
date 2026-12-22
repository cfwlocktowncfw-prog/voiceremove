package dev.voiceremove.core;

/** Converts Simple Voice Chat frames (48 kHz mono) to what the recogniser needs. */
public final class Audio {
    private Audio() {}

    /** 48 kHz 16-bit samples to 16 kHz little-endian bytes, averaging each group of three. */
    public static byte[] to16k(short[] in) {
        byte[] out = new byte[in.length / 3 * 2];
        for (int i = 0; i < in.length / 3; i++) {
            int v = (in[3 * i] + in[3 * i + 1] + in[3 * i + 2]) / 3;
            out[2 * i] = (byte) v;
            out[2 * i + 1] = (byte) (v >> 8);
        }
        return out;
    }
}

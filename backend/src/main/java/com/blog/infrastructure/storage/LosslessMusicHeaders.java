package com.blog.infrastructure.storage;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Path;
import java.util.HexFormat;

/** Structural validation of supported audio containers, without a native decoder. */
final class LosslessMusicHeaders {
    private static final int RIFF = 0x52494646;
    private static final int WAVE = 0x57415645;
    private static final int FMT = 0x666d7420;
    private static final int DATA = 0x64617461;
    private static final byte[] PCM_GUID = HexFormat.of().parseHex("0100000000001000800000aa00389b71");

    private LosslessMusicHeaders() {}

    static boolean isPcmWave(Path file) throws IOException {
        try (var audio = new RandomAccessFile(file.toFile(), "r")) {
            if (audio.length() < 12 || audio.readInt() != RIFF) return false;
            long end = 8 + uint32le(audio);
            if (end < 12 || end != audio.length() || audio.readInt() != WAVE) return false;
            int frameSize = 0;
            while (end - audio.getFilePointer() >= 8) {
                int chunk = audio.readInt();
                long size = uint32le(audio);
                long next = audio.getFilePointer() + size + (size & 1);
                if (next > end) return false;
                if (chunk == FMT) {
                    if (frameSize != 0 || (frameSize = pcmFrameSize(audio, size)) == 0) return false;
                } else if (chunk == DATA) {
                    return frameSize > 0 && size > 0 && size % frameSize == 0;
                }
                audio.seek(next);
            }
            return false;
        }
    }

    private static int pcmFrameSize(RandomAccessFile audio, long size) throws IOException {
        if (size < 16) return 0;
        int encoding = uint16le(audio);
        int channels = uint16le(audio);
        long sampleRate = uint32le(audio);
        long byteRate = uint32le(audio);
        int frameSize = uint16le(audio);
        int bits = uint16le(audio);
        if (encoding == 0xfffe) {
            if (size < 40) return 0;
            int extra = uint16le(audio);
            int validBits = uint16le(audio);
            audio.readInt(); // channel mask
            byte[] subtype = new byte[16];
            audio.readFully(subtype);
            if (extra < 22 || extra > size - 18 || validBits == 0 || validBits > bits
                    || !java.util.Arrays.equals(subtype, PCM_GUID)) return 0;
        } else if (encoding != 1) {
            return 0;
        }
        return switch (bits) {
            case 8, 16, 24, 32 -> channels > 0 && sampleRate > 0 && frameSize == channels * (bits / 8)
                    && byteRate == sampleRate * frameSize ? frameSize : 0;
            default -> 0;
        };
    }

    static boolean isNativeFlac(Path file) throws IOException {
        try (var audio = new RandomAccessFile(file.toFile(), "r")) {
            if (audio.length() < 46 || audio.readInt() != 0x664c6143) return false; // fLaC
            int header = audio.readInt();
            if ((header & 0x7fff_ffff) != 34 || !hasStreamInfo(audio)) return false;
            audio.seek(42); // signature + STREAMINFO header + STREAMINFO body
            while ((header & 0x8000_0000) == 0) {
                if (audio.length() - audio.getFilePointer() < 4) return false;
                header = audio.readInt();
                int type = (header >>> 24) & 0x7f;
                long next = audio.getFilePointer() + (header & 0xff_ffff);
                if (type < 1 || type > 6 || next > audio.length()) return false;
                audio.seek(next);
            }
            return hasFlacFrameHeader(audio);
        }
    }

    private static boolean hasStreamInfo(RandomAccessFile audio) throws IOException {
        int minimumBlock = audio.readUnsignedShort();
        int maximumBlock = audio.readUnsignedShort();
        audio.skipBytes(6); // min/max encoded frame sizes
        long properties = audio.readLong();
        long sampleRate = properties >>> 44;
        long bits = ((properties >>> 36) & 31) + 1;
        return minimumBlock >= 16 && maximumBlock >= minimumBlock && sampleRate > 0 && bits >= 4;
    }

    private static boolean hasFlacFrameHeader(RandomAccessFile audio) throws IOException {
        if (audio.length() - audio.getFilePointer() < 9) return false;
        int sync = audio.readUnsignedShort();
        int blockRate = audio.readUnsignedByte();
        int layout = audio.readUnsignedByte();
        if ((sync & 0xfffe) != 0xfff8 || blockRate >>> 4 == 0 || (blockRate & 15) == 15
                || layout >>> 4 > 10 || (layout & 1) != 0 || ((layout >>> 1) & 7) == 3) return false;
        // The first frame always has frame/sample number 0, encoded in one byte.
        if (audio.readUnsignedByte() != 0) return false;
        int crc = 0;
        for (int value : new int[] {sync >>> 8, sync & 255, blockRate, layout, 0}) crc = crc8(crc, value);
        int extra = switch (blockRate >>> 4) { case 6 -> 1; case 7 -> 2; default -> 0; };
        extra += switch (blockRate & 15) { case 12 -> 1; case 13, 14 -> 2; default -> 0; };
        if (audio.length() - audio.getFilePointer() < extra + 4) return false;
        for (int i = 0; i < extra; i++) crc = crc8(crc, audio.readUnsignedByte());
        return audio.readUnsignedByte() == crc;
    }

    private static int crc8(int crc, int value) {
        crc ^= value;
        for (int bit = 0; bit < 8; bit++) crc = ((crc << 1) ^ ((crc & 128) == 0 ? 0 : 7)) & 255;
        return crc;
    }

    private static int uint16le(RandomAccessFile audio) throws IOException {
        return Short.toUnsignedInt(Short.reverseBytes(audio.readShort()));
    }

    private static long uint32le(RandomAccessFile audio) throws IOException {
        return Integer.toUnsignedLong(Integer.reverseBytes(audio.readInt()));
    }
}

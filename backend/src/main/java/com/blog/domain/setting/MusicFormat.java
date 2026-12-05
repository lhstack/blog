package com.blog.domain.setting;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

public enum MusicFormat {
    MP3("mp3", "audio/mpeg"),
    WAV("wav", "audio/wav"),
    FLAC("flac", "audio/flac");

    // Shared by the upload use case and the streaming file writer.
    public static final long MAX_BYTES = 100L * 1024 * 1024;

    private final String extension;
    private final String mediaType;

    MusicFormat(String extension, String mediaType) {
        this.extension = extension;
        this.mediaType = mediaType;
    }

    public String extension() { return extension; }

    public String mediaType() { return mediaType; }

    public static Optional<MusicFormat> fromFilename(String name) {
        String normalized = name.toLowerCase(Locale.ROOT);
        return Arrays.stream(values()).filter(format -> normalized.endsWith("." + format.extension)).findFirst();
    }
}

package com.blog.infrastructure.storage;

import com.blog.domain.common.DomainException;
import com.blog.domain.setting.MusicFormat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class FileMusicStorageTest {
    @TempDir Path directory;

    @Test
    void findsLegacyMp3AndDeletesItWithoutMigration() throws Exception {
        var storage = new FileMusicStorage(directory.toString());
        var id = UUID.randomUUID();
        Path file = Files.createDirectories(directory.resolve("background-music")).resolve(id + ".mp3");
        Files.write(file, new byte[] {1});
        assertEquals(file, storage.find(id).orElseThrow().path());
        assertEquals("audio/mpeg", storage.find(id).orElseThrow().format().mediaType());
        storage.remove(id);
        assertTrue(storage.find(id).isEmpty());
    }

    @Test
    void storesPcmWaveAndRejectsMismatchedOrTruncatedAudio() throws Exception {
        var storage = new FileMusicStorage(directory.toString());
        var id = UUID.randomUUID();
        byte[] wave = ByteBuffer.allocate(48).order(ByteOrder.LITTLE_ENDIAN)
                .put(new byte[]{'R','I','F','F'}).putInt(40).put(new byte[]{'W','A','V','E','f','m','t',' '})
                .putInt(16).putShort((short) 1).putShort((short) 1).putInt(8000).putInt(16000)
                .putShort((short) 2).putShort((short) 16).put(new byte[]{'d','a','t','a'}).putInt(4).putInt(0).array();
        storage.store(id, MusicFormat.WAV, new ByteArrayInputStream(wave));
        var audio = storage.find(id).orElseThrow();
        assertEquals(MusicFormat.WAV, audio.format());
        assertArrayEquals(wave, Files.readAllBytes(audio.path()));
        for (var format : new MusicFormat[]{MusicFormat.MP3, MusicFormat.FLAC}) {
            assertThrows(DomainException.class, () -> storage.store(UUID.randomUUID(), format, new ByteArrayInputStream(wave)));
        }
        assertThrows(DomainException.class, () -> storage.store(UUID.randomUUID(), MusicFormat.WAV, new ByteArrayInputStream(wave, 0, 44)));
        try (var entries = Files.list(audio.path().getParent())) {
            assertEquals(1, entries.count());
        }
    }

    @Test
    void stopsAnOversizedStreamAndRemovesTheTemporaryFile() throws Exception {
        var storage = new FileMusicStorage(directory.toString());
        var id = UUID.randomUUID();
        var oversized = new InputStream() {
            @Override public int read() { return 0; }
            @Override public int read(byte[] bytes, int offset, int length) { return length; }
        };
        assertThrows(DomainException.class, () -> storage.store(id, MusicFormat.WAV, oversized));
        try (var entries = Files.list(directory.resolve("background-music"))) {
            assertEquals(0, entries.count());
        }
    }
}

package com.blog.domain.setting;

import java.io.InputStream;
import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;

public interface MusicStorage {
    void store(UUID id, MusicFormat format, InputStream source);

    Optional<AudioFile> find(UUID id);

    void remove(UUID id);

    record AudioFile(Path path, MusicFormat format) {}
}

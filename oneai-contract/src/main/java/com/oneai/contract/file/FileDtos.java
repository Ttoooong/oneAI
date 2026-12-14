package com.oneai.contract.file;

import java.time.Instant;

/**
 * 文件对象契约。
 */
public final class FileDtos {

    public record UploadedFileView(String fileId, String filename, long size, String contentType,
                                   Instant createdAt) {
    }

    private FileDtos() {
    }
}

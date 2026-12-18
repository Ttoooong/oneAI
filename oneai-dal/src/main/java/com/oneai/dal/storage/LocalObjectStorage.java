package com.oneai.dal.storage;

import com.oneai.common.error.ApiException;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/**
 * 本地磁盘实现，适合单机部署与开发。对象键按租户分目录，避免跨租户读取。
 */
public class LocalObjectStorage implements ObjectStorage {

    private final Path root;

    public LocalObjectStorage(Path root) {
        this.root = root.toAbsolutePath().normalize();
        try {
            Files.createDirectories(this.root);
        } catch (IOException ex) {
            throw new UncheckedIOException("无法创建存储目录: " + this.root, ex);
        }
    }

    @Override
    public String put(String tenantId, String filename, byte[] content, String contentType) {
        String safeName = filename == null || filename.isBlank()
                ? "file"
                : filename.replaceAll("[^A-Za-z0-9._\\-]", "_");
        String objectKey = tenantId + "/" + UUID.randomUUID() + "-" + safeName;
        Path target = resolve(objectKey);
        try {
            Files.createDirectories(target.getParent());
            Files.write(target, content);
        } catch (IOException ex) {
            throw ApiException.upstream("文件写入失败：" + ex.getMessage());
        }
        return objectKey;
    }

    @Override
    public byte[] get(String tenantId, String objectKey) {
        Path target = resolve(objectKey);
        if (!Files.exists(target)) {
            throw ApiException.notFound("文件不存在");
        }
        try (InputStream in = Files.newInputStream(target)) {
            return in.readAllBytes();
        } catch (IOException ex) {
            throw ApiException.upstream("文件读取失败：" + ex.getMessage());
        }
    }

    @Override
    public void delete(String tenantId, String objectKey) {
        try {
            Files.deleteIfExists(resolve(objectKey));
        } catch (IOException ex) {
            throw ApiException.upstream("文件删除失败：" + ex.getMessage());
        }
    }

    @Override
    public String type() {
        return "LOCAL";
    }

    /** 解析对象键到磁盘路径，并阻止越界访问。 */
    private Path resolve(String objectKey) {
        Path target = root.resolve(objectKey).normalize();
        if (!target.startsWith(root)) {
            throw ApiException.forbidden("非法的对象键");
        }
        return target;
    }
}

package com.oneai.dal.storage;

/**
 * 对象存储抽象。实现负责把二进制内容写入可寻址的对象键并可回读。
 */
public interface ObjectStorage {

    /**
     * 写入对象，返回可用于回读的键。
     */
    String put(String tenantId, String filename, byte[] content, String contentType);

    byte[] get(String tenantId, String objectKey);

    void delete(String tenantId, String objectKey);

    /** 存储实现类型标识，用于健康检查展示。 */
    String type();
}

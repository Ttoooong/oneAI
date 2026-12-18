package com.oneai.kb;

import com.oneai.common.error.ApiException;
import com.oneai.contract.file.FileDtos.UploadedFileView;
import com.oneai.dal.entity.FileEntity;
import com.oneai.dal.repo.FileRepository;
import com.oneai.dal.storage.ObjectStorage;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * 文件上传服务：二进制进对象存储，元数据进 MySQL。
 */
@Service
public class FileService {

    private static final long MAX_FILE_SIZE = 20L * 1024 * 1024;

    private final FileRepository fileRepository;
    private final ObjectStorage objectStorage;

    public FileService(FileRepository fileRepository, ObjectStorage objectStorage) {
        this.fileRepository = fileRepository;
        this.objectStorage = objectStorage;
    }

    @Transactional
    public UploadedFileView upload(String tenantId, String userId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw ApiException.validation("上传文件为空");
        }
        if (file.getSize() > MAX_FILE_SIZE) {
            throw ApiException.validation("文件超过 20MB 上限");
        }
        String filename = file.getOriginalFilename() == null ? "file" : file.getOriginalFilename();
        byte[] content;
        try {
            content = file.getBytes();
        } catch (java.io.IOException ex) {
            throw ApiException.upstream("读取上传文件失败：" + ex.getMessage());
        }

        String objectKey = objectStorage.put(tenantId, filename, content, file.getContentType());

        FileEntity entity = new FileEntity();
        entity.setId(UUID.randomUUID().toString());
        entity.setTenantId(tenantId);
        entity.setUserId(userId);
        entity.setFilename(filename);
        entity.setObjectKey(objectKey);
        entity.setContentType(file.getContentType());
        entity.setSizeBytes(file.getSize());
        entity.setCreatedAt(Instant.now());
        fileRepository.save(entity);

        return new UploadedFileView(entity.getId(), entity.getFilename(), entity.getSizeBytes(),
                entity.getContentType(), entity.getCreatedAt());
    }
}

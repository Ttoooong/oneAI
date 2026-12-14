package com.oneai.api.web;

import com.oneai.account.AuthContext;
import com.oneai.common.api.ApiResult;
import com.oneai.contract.file.FileDtos.UploadedFileView;
import com.oneai.kb.FileService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 文件上传。
 */
@RestController
@RequestMapping("/api/v1/files")
public class FileController {

    private final FileService fileService;

    public FileController(FileService fileService) {
        this.fileService = fileService;
    }

    @PostMapping
    public ApiResult<UploadedFileView> upload(@RequestParam("file") MultipartFile file,
                                              HttpServletRequest servletRequest) {
        return ApiResult.ok(RequestIds.of(servletRequest),
                fileService.upload(AuthContext.tenantId(), AuthContext.userId(), file));
    }
}

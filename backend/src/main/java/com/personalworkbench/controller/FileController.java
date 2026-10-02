package com.personalworkbench.controller;

import com.personalworkbench.common.BizException;
import com.personalworkbench.common.Result;
import com.personalworkbench.dto.resp.Responses;
import com.personalworkbench.service.FileService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

@RestController
@RequestMapping("/api/files")
public class FileController {

    private final FileService fileService;

    public FileController(FileService fileService) {
        this.fileService = fileService;
    }

    @PostMapping("/upload")
    public Result<Responses.FileUploadVO> upload(@RequestParam("file") MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw BizException.badRequest("上传文件不能为空");
        }
        try {
            return Result.ok(fileService.store(file.getBytes(), file.getOriginalFilename()));
        } catch (IOException ex) {
            throw new BizException(500, "读取上传文件失败");
        }
    }
}

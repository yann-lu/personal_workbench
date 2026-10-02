package com.personalworkbench.service;

import com.personalworkbench.common.BizException;
import com.personalworkbench.dto.resp.Responses;
import com.personalworkbench.entity.Attachment;
import com.personalworkbench.mapper.AttachmentMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;

@Slf4j
@Service
public class FileService {

    private static final DateTimeFormatter DIR_FMT = DateTimeFormatter.ofPattern("yyyy/MM");

    private final AttachmentMapper attachmentMapper;
    private final Path uploadRoot;

    public FileService(AttachmentMapper attachmentMapper,
                       @Value("${workbench.upload-dir}") String uploadDir) {
        this.attachmentMapper = attachmentMapper;
        this.uploadRoot = Paths.get(uploadDir).toAbsolutePath().normalize();
    }

    public Responses.FileUploadVO store(byte[] bytes, String originalName) {
        String mime = detectMime(bytes);
        String sha256 = sha256(bytes);
        String ext = extensionOf(mime);

        String relativeDir = LocalDate.now(FieldValueCodec.ZONE).format(DIR_FMT);
        String relativePath = relativeDir + "/" + sha256 + "." + ext;
        Path target = uploadRoot.resolve(relativePath).normalize();
        if (!target.startsWith(uploadRoot)) {
            throw BizException.badRequest("非法的存储路径");
        }

        try {
            if (!Files.exists(target)) {
                Files.createDirectories(target.getParent());
                Files.write(target, bytes);
            }
        } catch (IOException ex) {
            throw new BizException(500, "文件保存失败");
        }

        Integer width = null;
        Integer height = null;
        if (!"image/svg+xml".equals(mime)) {
            try {
                BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
                if (image != null) {
                    width = image.getWidth();
                    height = image.getHeight();
                }
            } catch (IOException ignored) {
                // 无法解析尺寸时宽高留空（如部分 webp）
            }
        }

        String name = originalName == null || originalName.isBlank() ? sha256 + "." + ext : originalName;
        Attachment attachment = new Attachment();
        attachment.setOriginalName(name);
        attachment.setStoredPath(relativePath);
        attachment.setMime(mime);
        attachment.setSizeBytes((long) bytes.length);
        attachment.setWidth(width);
        attachment.setHeight(height);
        attachment.setCreatedAt(java.time.LocalDateTime.now());
        attachmentMapper.insert(attachment);

        String url = "/uploads/" + relativePath;
        return new Responses.FileUploadVO(url, name, width, height, (long) bytes.length, mime);
    }

    private String detectMime(byte[] bytes) {
        if (bytes.length < 12) {
            throw BizException.badRequest("文件内容不合法");
        }
        if ((bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        if ((bytes[0] & 0xFF) == 0x89 && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G') {
            return "image/png";
        }
        if (bytes[0] == 'G' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == '8'
                && (bytes[4] == '7' || bytes[4] == '9') && bytes[5] == 'a') {
            return "image/gif";
        }
        if (bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P') {
            return "image/webp";
        }
        String text = new String(bytes, 0, Math.min(bytes.length, 4096), StandardCharsets.UTF_8).trim().toLowerCase();
        if (text.startsWith("<?xml") || text.startsWith("<!--") || text.startsWith("<svg")) {
            if (text.contains("<svg")) {
                return "image/svg+xml";
            }
        }
        throw BizException.badRequest("仅支持 jpeg/png/gif/webp/svg 图片");
    }

    private String extensionOf(String mime) {
        return switch (mime) {
            case "image/jpeg" -> "jpg";
            case "image/png" -> "png";
            case "image/gif" -> "gif";
            case "image/webp" -> "webp";
            case "image/svg+xml" -> "svg";
            default -> throw BizException.badRequest("不支持的图片类型");
        };
    }

    private String sha256(byte[] bytes) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(bytes));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }
}

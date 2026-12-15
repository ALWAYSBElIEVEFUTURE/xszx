package com.yunshu.zhixue.modules.system.service;

import com.yunshu.zhixue.common.exception.BizException;
import com.yunshu.zhixue.common.exception.ErrorCode;
import com.yunshu.zhixue.config.MinioProperties;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

/**
 * 管理端图片上传服务（A-F01）：JPG/PNG 魔数校验、≤10MB、校验图片可读，写入 MinIO。
 */
@Service
public class AdminFileService {

    private static final Logger log = LoggerFactory.getLogger(AdminFileService.class);
    private static final long MAX_FILE_SIZE = 10L * 1024 * 1024;
    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter DAY_PATH_FORMATTER = DateTimeFormatter.ofPattern("yyyy/MM/dd");

    private final MinioClient minioClient;
    private final MinioProperties minioProperties;

    public AdminFileService(MinioClient minioClient, MinioProperties minioProperties) {
        this.minioClient = minioClient;
        this.minioProperties = minioProperties;
    }

    /**
     * 上传图片并返回站内直链 /files/{bucket}/{yyyy/MM/dd}/{uuid}.{ext}。
     */
    public String uploadImage(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BizException(ErrorCode.FILE_INVALID, "请选择要上传的图片");
        }
        if (file.getSize() > MAX_FILE_SIZE) {
            throw new BizException(ErrorCode.FILE_INVALID, "图片大小不能超过 10MB");
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException ex) {
            throw new BizException(ErrorCode.FILE_INVALID, "图片读取失败");
        }

        String extension = detectImageExtension(bytes);
        if (extension == null) {
            throw new BizException(ErrorCode.FILE_INVALID, "仅支持 JPG/PNG 格式的图片");
        }
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
            if (image == null) {
                throw new BizException(ErrorCode.FILE_INVALID, "图片文件已损坏或格式不正确");
            }
        } catch (IOException ex) {
            throw new BizException(ErrorCode.FILE_INVALID, "图片解析失败");
        }

        String contentType = "png".equals(extension) ? "image/png" : "image/jpeg";
        String objectName = LocalDate.now(SHANGHAI).format(DAY_PATH_FORMATTER) + "/"
                + UUID.randomUUID().toString().replace("-", "") + "." + extension;
        String bucket = minioProperties.getBucket();
        try {
            minioClient.putObject(PutObjectArgs.builder()
                    .bucket(bucket)
                    .object(objectName)
                    .stream(new ByteArrayInputStream(bytes), bytes.length, -1)
                    .contentType(contentType)
                    .build());
        } catch (Exception ex) {
            log.error("上传图片到 MinIO 失败, object={}", objectName, ex);
            throw new BizException(ErrorCode.INTERNAL_ERROR, "图片上传失败，请稍后重试");
        }
        return "/files/" + bucket + "/" + objectName;
    }

    /** 按文件头魔数识别图片类型，返回扩展名；无法识别返回 null */
    private String detectImageExtension(byte[] bytes) {
        if (bytes.length >= 3
                && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF) {
            return "jpg";
        }
        if (bytes.length >= 8
                && (bytes[0] & 0xFF) == 0x89 && (bytes[1] & 0xFF) == 0x50
                && (bytes[2] & 0xFF) == 0x4E && (bytes[3] & 0xFF) == 0x47
                && (bytes[4] & 0xFF) == 0x0D && (bytes[5] & 0xFF) == 0x0A
                && (bytes[6] & 0xFF) == 0x1A && (bytes[7] & 0xFF) == 0x0A) {
            return "png";
        }
        return null;
    }
}

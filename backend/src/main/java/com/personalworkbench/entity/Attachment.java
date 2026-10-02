package com.personalworkbench.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("attachment")
public class Attachment {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long taskId;

    private String originalName;

    private String storedPath;

    private String mime;

    private Long sizeBytes;

    private Integer width;

    private Integer height;

    private LocalDateTime createdAt;
}

package com.personalworkbench.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("field")
public class Field {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long projectId;

    private String name;

    private String type;

    private String optionsJson;

    private Integer isBuiltin;

    private Integer width;

    private Integer sort;

    private Integer hiddenDefault;
}

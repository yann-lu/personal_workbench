package com.personalworkbench.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "workbench.ai")
public class WorkbenchAiProperties {
    /** 未指定项目时的默认 projectId（可选） */
    private Long defaultProjectId;
}
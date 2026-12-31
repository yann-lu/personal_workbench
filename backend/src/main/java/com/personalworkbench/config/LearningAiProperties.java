package com.personalworkbench.config;

import lombok.Data;
import lombok.ToString;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 学习计划 AI 生成所用的本机模型网关配置。
 *
 * <p>仅由后端读取环境变量；API Key 不进入前端响应或日志。
 *
 * @author luyan
 */
@Data
@Component
@ConfigurationProperties(prefix = "workbench.learning.ai")
public class LearningAiProperties {
    private String baseUrl = "";
    private String model = "opendesign/deepseek-v4.1-flash-1214";
    @ToString.Exclude
    private String apiKey = "";
    private int timeoutSeconds = 60;
}

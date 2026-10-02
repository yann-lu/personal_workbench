package com.personalworkbench.config;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Data
@Validated
@ConfigurationProperties(prefix = "workbench.jwt")
public class JwtProps {

    @NotBlank
    private String secret;

    @Min(1)
    private int expireDays = 30;
}

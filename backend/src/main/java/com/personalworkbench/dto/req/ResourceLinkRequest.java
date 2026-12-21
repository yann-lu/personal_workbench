package com.personalworkbench.dto.req;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * @author luyan
 * @classname ResourceLinkRequest
 * @description 云端 HTTPS 资源参数
 * @since 2026-12-19
 */
public record ResourceLinkRequest(@NotBlank @Size(max = 128) String name,
                                  @NotBlank @Size(max = 512) String url,
                                  @Size(max = 512) String description,
                                  @Size(max = 64) String category,
                                  @Size(max = 256) String tags,
                                  Long projectId) {
}

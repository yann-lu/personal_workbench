package com.personalworkbench.dto.req;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AiTokenCreateRequest(@NotBlank @Size(max = 64) String name, String scopes) {
}
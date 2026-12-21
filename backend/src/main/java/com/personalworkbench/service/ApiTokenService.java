package com.personalworkbench.service;

import com.personalworkbench.common.ApiTokenContext;
import com.personalworkbench.common.BizException;
import com.personalworkbench.dto.req.AiTokenCreateRequest;
import com.personalworkbench.dto.resp.AiTokenCreatedResponse;
import com.personalworkbench.dto.resp.AiTokenSummaryResponse;
import com.personalworkbench.entity.User;
import com.personalworkbench.mapper.AiApiTokenMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class ApiTokenService {
    private static final String PREFIX = "wb_";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final AiApiTokenMapper tokenMapper;

    private static String now() {
        return LocalDateTime.now(FieldValueCodec.ZONE).toString();
    }

    private static String sha256Hex(String raw) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-256 不可用", ex);
        }
    }

    public Optional<User> authenticate(String bearerToken) {
        if (bearerToken == null || !bearerToken.startsWith(PREFIX) || bearerToken.length() < 20) {
            return Optional.empty();
        }
        String hash = sha256Hex(bearerToken);
        Optional<AiApiTokenMapper.ActiveToken> active = tokenMapper.findActiveToken(hash);
        if (active.isEmpty()) {
            return Optional.empty();
        }
        ApiTokenContext.setScopes(active.get().scopes());
        tokenMapper.touchLastUsed(active.get().id(), now());
        return tokenMapper.findUserByTokenHash(hash, now());
    }

    @Transactional
    public AiTokenCreatedResponse create(AiTokenCreateRequest request) {
        String name = request.name().trim();
        if (name.isEmpty()) {
            throw BizException.badRequest("名称不能为空");
        }
        String scopes = normalizeScopes(request.scopes());
        byte[] secret = new byte[32];
        RANDOM.nextBytes(secret);
        String token = PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(secret);
        String hash = sha256Hex(token);
        if (tokenMapper.existsActiveHash(hash)) {
            throw BizException.badRequest("令牌冲突，请重试");
        }
        String tokenPrefix = token.substring(0, Math.min(12, token.length()));
        String createdAt = now();
        Long id = tokenMapper.insert(name, tokenPrefix, hash, scopes, createdAt);
        return new AiTokenCreatedResponse(id, name, token, tokenPrefix,
                LocalDateTime.parse(createdAt.replace(' ', 'T')));
    }

    private static String normalizeScopes(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        java.util.LinkedHashSet<String> set = new java.util.LinkedHashSet<>();
        for (String part : raw.split(",")) {
            String s = part.trim();
            if (s.isEmpty()) {
                continue;
            }
            if (!"issues".equals(s) && !"requirements".equals(s)) {
                throw BizException.badRequest("scope 仅支持 issues、requirements（逗号分隔；留空表示全部）");
            }
            set.add(s);
        }
        return set.isEmpty() ? null : String.join(",", set);
    }

    @Transactional(readOnly = true)
    public List<AiTokenSummaryResponse> list() {
        return tokenMapper.listAll();
    }

    @Transactional
    public void revoke(Long id) {
        tokenMapper.revoke(id, now());
    }
}
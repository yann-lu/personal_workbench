package com.personalworkbench.config;

import com.personalworkbench.common.ApiTokenContext;
import com.personalworkbench.common.BizException;
import com.personalworkbench.common.UserContext;
import com.personalworkbench.entity.User;
import com.personalworkbench.mapper.UserMapper;
import com.personalworkbench.service.ApiTokenService;
import io.jsonwebtoken.Claims;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

@Component
public class JwtAuthInterceptor implements HandlerInterceptor {

    private final JwtService jwtService;
    private final UserMapper userMapper;
    private final ApiTokenService apiTokenService;

    public JwtAuthInterceptor(JwtService jwtService, UserMapper userMapper, ApiTokenService apiTokenService) {
        this.jwtService = jwtService;
        this.userMapper = userMapper;
        this.apiTokenService = apiTokenService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            throw BizException.unauthorized("缺少登录凭证");
        }
        String token = header.substring(7).trim();
        if (token.startsWith("wb_")) {
            User apiUser = apiTokenService.authenticate(token).orElse(null);
            if (apiUser == null) {
                throw BizException.unauthorized("API 令牌无效或已撤销");
            }
            UserContext.set(apiUser);
            if (isTokenAdminOnly(request)) {
                throw BizException.unauthorized("API 令牌不可管理令牌");
            }
            enforceTokenScope(request);
            return true;
        }
        final Claims claims;
        try {
            claims = jwtService.parse(token);
        } catch (Exception ex) {
            throw BizException.unauthorized("登录凭证无效或已过期");
        }
        Long userId;
        try {
            userId = Long.valueOf(claims.getSubject());
        } catch (NumberFormatException ex) {
            throw BizException.unauthorized("登录凭证无效");
        }
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw BizException.unauthorized("用户不存在");
        }
        UserContext.set(user);
        return true;
    }

    private boolean isTokenAdminOnly(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path.startsWith("/api/ai/tokens");
    }

    private void enforceTokenScope(HttpServletRequest request) {
        String path = request.getRequestURI();
        if (path.startsWith("/api/ai/issues") && !ApiTokenContext.hasScope("issues")) {
            throw BizException.unauthorized("API 令牌缺少 issues 权限");
        }
        if ((path.startsWith("/api/ai/requirements") || path.equals("/api/ai/projects"))
                && !ApiTokenContext.hasScope("requirements")) {
            throw BizException.unauthorized("API 令牌缺少 requirements 权限");
        }
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        UserContext.clear();
        ApiTokenContext.clear();
    }
}

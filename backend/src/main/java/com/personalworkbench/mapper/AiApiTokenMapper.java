package com.personalworkbench.mapper;

import com.personalworkbench.dto.resp.AiTokenSummaryResponse;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.personalworkbench.entity.User;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class AiApiTokenMapper {
    private final JdbcTemplate jdbc;
    private final UserMapper userMapper;

    private static LocalDateTime date(String raw) {
        return raw == null ? null : LocalDateTime.parse(raw.replace(' ', 'T'));
    }

    private static final RowMapper<AiTokenSummaryResponse> SUMMARY_ROW = (rs, rowNum) ->
            new AiTokenSummaryResponse(rs.getLong("id"), rs.getString("name"), rs.getString("token_prefix"),
                    date(rs.getString("created_at")),
                    date(rs.getString("revoked_at")),
                    date(rs.getString("last_used_at")));

    public Long insert(String name, String prefix, String hash, String scopes, String now) {
        jdbc.update("INSERT INTO ai_api_token (name, token_prefix, token_hash, scopes, created_at)"
                        + " VALUES (?, ?, ?, ?, ?)",
                name, prefix, hash, scopes, now);
        return jdbc.queryForObject("SELECT last_insert_rowid()", Long.class);
    }

    public record ActiveToken(Long id, String scopes) {}

    public Optional<ActiveToken> findActiveToken(String hash) {
        List<ActiveToken> rows = jdbc.query(
                "SELECT id, scopes FROM ai_api_token WHERE token_hash = ? AND revoked_at IS NULL LIMIT 1",
                (rs, rowNum) -> new ActiveToken(rs.getLong("id"), rs.getString("scopes")), hash);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    public List<AiTokenSummaryResponse> listAll() {
        return jdbc.query("SELECT id, name, token_prefix, created_at, revoked_at, last_used_at"
                        + " FROM ai_api_token ORDER BY id DESC",
                SUMMARY_ROW);
    }

    public void revoke(Long id, String now) {
        jdbc.update("UPDATE ai_api_token SET revoked_at = ? WHERE id = ? AND revoked_at IS NULL", now, id);
    }

    public void touchLastUsed(Long id, String now) {
        jdbc.update("UPDATE ai_api_token SET last_used_at = ? WHERE id = ?", now, id);
    }

    public Optional<User> findUserByTokenHash(String hash, String now) {
        List<Long> ids = jdbc.query(
                "SELECT id FROM ai_api_token WHERE token_hash = ? AND revoked_at IS NULL LIMIT 1",
                (rs, rowNum) -> rs.getLong("id"), hash);
        if (ids.isEmpty()) {
            return Optional.empty();
        }
        List<User> users = userMapper.selectList(Wrappers.<User>lambdaQuery().last("LIMIT 1"));
        return users.isEmpty() ? Optional.empty() : Optional.of(users.get(0));
    }

    public boolean existsActiveHash(String hash) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(1) FROM ai_api_token WHERE token_hash = ? AND revoked_at IS NULL",
                Integer.class, hash);
        return count != null && count > 0;
    }
}
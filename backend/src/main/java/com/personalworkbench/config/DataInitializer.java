package com.personalworkbench.config;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.personalworkbench.entity.User;
import com.personalworkbench.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

@Slf4j
@Component
@RequiredArgsConstructor
public class DataInitializer implements CommandLineRunner {

    private final UserMapper userMapper;
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    @Override
    public void run(String... args) {
        Long count = userMapper.selectCount(new QueryWrapper<User>().eq("username", "admin"));
        if (count != null && count > 0) {
            return;
        }
        User admin = new User();
        admin.setUsername("admin");
        admin.setPasswordHash(passwordEncoder.encode("admin123"));
        admin.setNickname("管理员");
        admin.setCreatedAt(LocalDateTime.now());
        userMapper.insert(admin);
        log.info("已创建默认管理员 admin/admin123");
    }
}

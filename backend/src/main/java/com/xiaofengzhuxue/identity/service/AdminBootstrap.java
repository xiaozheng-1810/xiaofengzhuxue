package com.xiaofengzhuxue.identity.service;

import com.xiaofengzhuxue.identity.mapper.AccountMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class AdminBootstrap implements ApplicationRunner {
    private final AccountMapper mapper;
    private final PasswordEncoder encoder;
    private final String username;
    private final String password;

    public AdminBootstrap(AccountMapper mapper, PasswordEncoder encoder,
                          @Value("${app.bootstrap.username}") String username,
                          @Value("${app.bootstrap.password}") String password) {
        this.mapper = mapper;
        this.encoder = encoder;
        this.username = AccountService.normalize(username);
        this.password = password;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (username.isEmpty() && password.isEmpty()) {
            return;
        }
        if (username.isEmpty() || username.length() > 80 || password.isBlank()
                || !AccountService.passwordFitsBcrypt(password)) {
            throw new IllegalStateException("请配置有效的 APP_ADMIN_USERNAME 和 APP_ADMIN_PASSWORD");
        }
        if (mapper.findByUsername(username) != null) {
            return;
        }
        mapper.insertAdmin(username, encoder.encode(password));
        if (mapper.grantAdminRole(username) != 1) {
            throw new IllegalStateException("找不到初始化所需的系统管理员角色");
        }
    }
}

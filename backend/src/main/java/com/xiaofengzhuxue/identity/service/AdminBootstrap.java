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
    private final String centerUsername;
    private final String centerPassword;

    public AdminBootstrap(AccountMapper mapper, PasswordEncoder encoder,
                          @Value("${app.bootstrap.username}") String username,
                          @Value("${app.bootstrap.password}") String password,
                          @Value("${app.bootstrap.center-username}") String centerUsername,
                          @Value("${app.bootstrap.center-password}") String centerPassword) {
        this.mapper = mapper;
        this.encoder = encoder;
        this.username = AccountService.normalize(username);
        this.password = password;
        this.centerUsername = AccountService.normalize(centerUsername);
        this.centerPassword = centerPassword;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        provision(username, password, "ADMIN", "系统管理员");
        provision(centerUsername, centerPassword, "CENTER", "资助管理中心");
    }

    private void provision(String username, String password, String role, String displayName) {
        if (username.isEmpty() && password.isEmpty()) {
            return;
        }
        if (username.isEmpty() || username.length() > 80 || password.isBlank()
                || !AccountService.passwordFitsBcrypt(password)) {
            throw new IllegalStateException("请为初始化角色 " + role + " 配置有效的账号和密码");
        }
        if (mapper.findByUsername(username) != null) {
            return;
        }
        mapper.insertAccount(username, encoder.encode(password), displayName);
        long accountId = mapper.findByUsername(username).id();
        if (mapper.grantRole(accountId, role) != 1) {
            throw new IllegalStateException("找不到初始化所需角色 " + role);
        }
    }
}

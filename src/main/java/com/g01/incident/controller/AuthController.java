package com.g01.incident.controller;

import com.g01.incident.common.Result;
import com.g01.incident.dto.Login;
import com.g01.incident.dto.PasswordChange;
import com.g01.incident.dto.Register;
import com.g01.incident.security.UserContext;
import com.g01.incident.service.AccountService;
import com.g01.incident.vo.Token;
import com.g01.incident.vo.User;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

/** 账号认证接口（契约 #02-#05）：注册、登录、个人资料、修改密码。 */
@RestController
@RequestMapping("/api")
public class AuthController {
    private final AccountService accounts;

    public AuthController(AccountService accounts) {
        this.accounts = accounts;
    }

    @PostMapping("/auth/register")
    public Result<User> register(@Valid @RequestBody Register body) {
        return Result.ok(accounts.register(body));
    }

    @PostMapping("/auth/login")
    public Result<Token> login(@Valid @RequestBody Login body) {
        return Result.ok(accounts.login(body));
    }

    @GetMapping("/auth/profile")
    public Result<User> profile() {
        return Result.ok(accounts.user(UserContext.currentUserId(), false));
    }

    @PutMapping("/auth/password")
    public Result<Void> password(@RequestBody PasswordChange body) {
        accounts.password(body);
        return Result.ok();
    }
}

package com.g01.incident.controller;

import com.g01.incident.common.PageResponse;
import com.g01.incident.common.Result;
import com.g01.incident.common.enums.UserRole;
import com.g01.incident.common.util.Texts;
import com.g01.incident.dto.RoleChange;
import com.g01.incident.dto.StatusChange;
import com.g01.incident.security.RequireRole;
import com.g01.incident.service.AccountService;
import com.g01.incident.vo.User;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import static com.g01.incident.common.enums.UserRole.ADMIN;

/** 账号管理接口（契约 #06-#08）：列表分页、角色调整、启停控制，仅管理员可用。 */
@RestController
@RequestMapping("/api")
@Validated
public class UserController {
    private final AccountService accounts;

    public UserController(AccountService accounts) {
        this.accounts = accounts;
    }

    @GetMapping("/users")
    @RequireRole(ADMIN)
    public Result<PageResponse<User>> users(@RequestParam(required=false) String username,
            @RequestParam(required=false) UserRole role, @RequestParam(required=false) @Min(0) @Max(1) Integer status,
            @RequestParam(defaultValue="1") @Positive int page, @RequestParam(defaultValue="20") @Min(1) @Max(100) int size) {
        return Result.ok(accounts.list(Texts.normalize(username), role, status, page, size));
    }

    @PutMapping("/users/{id}/role")
    @RequireRole(ADMIN)
    public Result<User> role(@PathVariable @Positive long id, @Valid @RequestBody RoleChange body) {
        return Result.ok(accounts.change(id, body.role(), null));
    }

    @PutMapping("/users/{id}/status")
    @RequireRole(ADMIN)
    public Result<User> status(@PathVariable @Positive long id, @Valid @RequestBody StatusChange body) {
        return Result.ok(accounts.change(id, null, body.status()));
    }
}

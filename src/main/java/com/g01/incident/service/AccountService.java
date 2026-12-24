package com.g01.incident.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.g01.incident.common.PageResponse;
import com.g01.incident.common.enums.UserRole;
import com.g01.incident.exception.BusinessException;
import com.g01.incident.dto.Login;
import com.g01.incident.dto.PasswordChange;
import com.g01.incident.dto.Register;
import com.g01.incident.security.PasswordPolicy;
import com.g01.incident.vo.Token;
import com.g01.incident.vo.User;
import com.g01.incident.mapper.UserMapper;
import com.g01.incident.security.JwtTokenProvider;
import com.g01.incident.security.UserContext;
import java.util.Optional;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static com.g01.incident.common.ErrorCode.*;
import static com.g01.incident.common.enums.UserRole.ADMIN;

@Service
public class AccountService {
    private final UserMapper users;
    private final AdminAudit audit;
    private final PasswordEncoder encoder;
    private final JwtTokenProvider jwt;

    public AccountService(UserMapper users, AdminAudit audit, PasswordEncoder encoder, JwtTokenProvider jwt) {
        this.users = users;
        this.audit = audit;
        this.encoder = encoder;
        this.jwt = jwt;
    }

    @Transactional
    public User register(Register input) {
        if (!PasswordPolicy.validPassword(input.password())) throw new BusinessException(PARAM_INVALID);
        users.register(input.username(), encoder.encode(input.password()), input.realName(),
                input.department(), input.phone());
        return users.findByUsername(input.username());
    }

    public Token login(Login input) {
        if (!PasswordPolicy.validPassword(input.password())) throw new BusinessException(AUTH_FAILED);
        var credentials = users.credentials(input.username());
        if (credentials == null || !encoder.matches(input.password(), credentials.passwordHash())) {
            throw new BusinessException(AUTH_FAILED);
        }
        String token = jwt.createToken(credentials.id(), credentials.username(),
                credentials.role(), credentials.tokenVersion());
        return new Token(token, "Bearer", jwt.expireSeconds());
    }

    @Transactional
    public void password(PasswordChange input) {
        if (!PasswordPolicy.validPassword(input.oldPassword()) || !PasswordPolicy.validPassword(input.newPassword())) {
            throw new BusinessException(PARAM_INVALID);
        }
        long id = UserContext.currentUserId();
        String hash = users.lockPassword(id);
        if (!encoder.matches(input.oldPassword(), hash)) throw new BusinessException(PARAM_INVALID);
        users.changePassword(id, encoder.encode(input.newPassword()));
    }

    public User user(long id, boolean lock) {
        return Optional.ofNullable(users.find(id, lock))
                .orElseThrow(() -> new BusinessException(RESOURCE_NOT_FOUND));
    }

    @Transactional(readOnly=true)
    public PageResponse<User> list(String name, UserRole role, Integer status, int page, int size) {
        var rows = users.search(new Page<>(page, size), name == null ? "" : name, role, status);
        return PageResponse.of(rows.getRecords(), page, size, rows.getTotal());
    }

    @Transactional
    public User change(long id, UserRole role, Integer status) {
        // 账号按自增主键创建且不物理删除。先锁固定的最小主键行，串行化角色和状态写入。
        // 等待者尚未触及角色索引，不会持有阻碍前一事务更新的间隙锁。随后用当前读复核。
        users.lockFirstId();
        var admins = users.lockAdmins();
        if (!admins.contains(UserContext.currentUserId())) throw new BusinessException(ROLE_FORBIDDEN);
        User before = user(id, true);
        UserRole nextRole = role == null ? before.role() : role;
        int nextStatus = status == null ? before.status() : status;
        if (nextRole == before.role() && nextStatus == before.status()) return before;
        if (admins.size() == 1 && admins.contains(id) && (nextRole != ADMIN || nextStatus == 0)) {
            throw new BusinessException(LAST_ADMIN_PROTECTED);
        }
        int increment = before.status() == 1 && nextStatus == 0 ? 1 : 0;
        users.changeAccess(id, nextRole, nextStatus, increment);
        User after = user(id, true);
        audit.user(before, after);
        return after;
    }
}

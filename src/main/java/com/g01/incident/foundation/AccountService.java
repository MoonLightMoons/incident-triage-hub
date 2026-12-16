package com.g01.incident.foundation;

import com.g01.incident.common.PageResponse;
import com.g01.incident.common.enums.UserRole;
import com.g01.incident.exception.BusinessException;
import com.g01.incident.foundation.Models.*;
import com.g01.incident.security.JwtTokenProvider;
import com.g01.incident.security.UserContext;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static com.g01.incident.common.ErrorCode.*;
import static com.g01.incident.common.enums.UserRole.ADMIN;

@Service
public class AccountService {
    private static final String VIEW = "SELECT id,username,real_name,role,department,phone,status FROM sys_user ";
    private static final DataClassRowMapper<User> USERS = new DataClassRowMapper<>(User.class);
    private final JdbcTemplate db;
    private final AdminAudit audit;
    private final PasswordEncoder encoder;
    private final JwtTokenProvider jwt;

    public AccountService(JdbcTemplate db, AdminAudit audit, PasswordEncoder encoder, JwtTokenProvider jwt) {
        this.db = db;
        this.audit = audit;
        this.encoder = encoder;
        this.jwt = jwt;
    }

    @Transactional
    public User register(Register input) {
        if (!Models.validPassword(input.password())) throw new BusinessException(PARAM_INVALID);
        db.update("""
                INSERT INTO sys_user(username,password_hash,real_name,role,department,phone,created_at,updated_at)
                VALUES (?,?,?,'REPORTER',?,?,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))
                """, input.username(), encoder.encode(input.password()), input.realName(), input.department(), input.phone());
        return db.queryForObject(VIEW + "WHERE username=?", USERS, input.username());
    }

    public Token login(Login input) {
        if (!Models.validPassword(input.password())) throw new BusinessException(AUTH_FAILED);
        return db.query("""
                SELECT id,password_hash,username,role,token_version FROM sys_user WHERE username=? AND status=1
                """, rs -> {
            if (!rs.next() || !encoder.matches(input.password(), rs.getString("password_hash"))) {
                throw new BusinessException(AUTH_FAILED);
            }
            String token = jwt.createToken(rs.getLong("id"), rs.getString("username"),
                    UserRole.valueOf(rs.getString("role")), rs.getInt("token_version"));
            return new Token(token, "Bearer", jwt.expireSeconds());
        }, input.username());
    }

    @Transactional
    public void password(PasswordChange input) {
        if (!Models.validPassword(input.oldPassword()) || !Models.validPassword(input.newPassword())) {
            throw new BusinessException(PARAM_INVALID);
        }
        long id = UserContext.currentUserId();
        String hash = db.queryForObject("SELECT password_hash FROM sys_user WHERE id=? FOR UPDATE", String.class, id);
        if (!encoder.matches(input.oldPassword(), hash)) throw new BusinessException(PARAM_INVALID);
        db.update("UPDATE sys_user SET password_hash=?,token_version=token_version+1,updated_at=UTC_TIMESTAMP(6) WHERE id=?",
                encoder.encode(input.newPassword()), id);
    }

    public User user(long id, boolean lock) {
        return db.query(VIEW + "WHERE id=?" + (lock ? " FOR UPDATE" : ""), USERS, id)
                .stream().findFirst().orElseThrow(() -> new BusinessException(RESOURCE_NOT_FOUND));
    }

    @Transactional(readOnly=true)
    public PageResponse<User> list(String name, UserRole role, Integer status, int page, int size) {
        String where = "WHERE LOCATE(?,username)>0 AND role=COALESCE(?,role) AND status=COALESCE(?,status)";
        String search = name == null ? "" : name;
        String filter = role == null ? null : role.name();
        long total = db.queryForObject("SELECT COUNT(*) FROM sys_user " + where, Long.class, search, filter, status);
        var items = db.query(VIEW + where + " ORDER BY id DESC LIMIT ? OFFSET ?", USERS,
                search, filter, status, size, (page - 1L) * size);
        return PageResponse.of(items, page, size, total);
    }

    @Transactional
    public User change(long id, UserRole role, Integer status) {
        // 账号按自增主键创建且不物理删除。先锁固定的最小主键行，串行化角色和状态写入。
        // 等待者尚未触及角色索引，不会持有阻碍前一事务更新的间隙锁。随后用当前读复核。
        db.queryForObject("SELECT id FROM sys_user FORCE INDEX (PRIMARY) ORDER BY id LIMIT 1 FOR UPDATE",
                Long.class);
        var admins = db.queryForList("""
                SELECT id FROM sys_user WHERE role='ADMIN' AND status=1 ORDER BY id FOR UPDATE
                """, Long.class);
        if (!admins.contains(UserContext.currentUserId())) throw new BusinessException(ROLE_FORBIDDEN);
        User before = user(id, true);
        UserRole nextRole = role == null ? before.role() : role;
        int nextStatus = status == null ? before.status() : status;
        if (nextRole == before.role() && nextStatus == before.status()) return before;
        if (admins.size() == 1 && admins.contains(id) && (nextRole != ADMIN || nextStatus == 0)) {
            throw new BusinessException(LAST_ADMIN_PROTECTED);
        }
        int increment = before.status() == 1 && nextStatus == 0 ? 1 : 0;
        db.update("""
                UPDATE sys_user SET role=?,status=?,token_version=token_version+?,updated_at=UTC_TIMESTAMP(6) WHERE id=?
                """, nextRole.name(), nextStatus, increment, id);
        User after = user(id, true);
        audit.user(before, after);
        return after;
    }
}

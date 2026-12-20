package com.g01.incident.mapper;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.g01.incident.common.enums.UserRole;
import com.g01.incident.foundation.Models.User;
import com.g01.incident.security.AuthState;
import java.util.List;
import org.apache.ibatis.annotations.Param;

public interface UserMapper {
    record Credentials(long id, String passwordHash, String username, UserRole role, int tokenVersion) {}

    void register(@Param("username") String username, @Param("hash") String hash,
                  @Param("realName") String realName, @Param("department") String department,
                  @Param("phone") String phone);
    User findByUsername(@Param("username") String username);
    Credentials credentials(@Param("username") String username);
    AuthState authState(@Param("id") long id);
    String realName(@Param("id") long id);
    UserRole lockActiveRole(@Param("id") long id, @Param("version") int version);
    String lockPassword(@Param("id") long id);
    void changePassword(@Param("id") long id, @Param("hash") String hash);
    User find(@Param("id") long id, @Param("lock") boolean lock);
    IPage<User> search(IPage<User> page, @Param("name") String name,
                       @Param("role") UserRole role, @Param("status") Integer status);
    Long lockFirstId();
    List<Long> lockAdmins();
    void changeAccess(@Param("id") long id, @Param("role") UserRole role,
                      @Param("status") int status, @Param("increment") int increment);
}

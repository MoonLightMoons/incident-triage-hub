package com.g01.incident.vo;

import com.g01.incident.common.enums.UserRole;

public record User(long id, String username, String realName, UserRole role,
                   String department, String phone, int status) {}

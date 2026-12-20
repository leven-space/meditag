package com.meditag.server.dto;

import com.meditag.server.domain.AppUser;
import java.time.Instant;

/** 用户信息视图：手机号脱敏后再返回。 */
public record UserView(
        String id,
        String phone,
        String nickname,
        String status,
        Instant createdAt,
        Instant lastLoginAt,
        boolean admin
) {
    public static UserView of(AppUser user) {
        return new UserView(user.getId(), maskPhone(user.getPhone()), user.getNickname(),
                user.getStatus(), user.getCreatedAt(), user.getLastLoginAt(), user.isAdmin());
    }

    private static String maskPhone(String phone) {
        if (phone == null || phone.length() != 11) {
            return phone;
        }
        return phone.substring(0, 3) + "****" + phone.substring(7);
    }
}

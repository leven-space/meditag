package com.meditag.server.repository;

import com.meditag.server.domain.AppUser;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface AppUserRepository extends JpaRepository<AppUser, String> {
    Optional<AppUser> findByPhone(String phone);
    boolean existsByPhone(String phone);
    /** UI/UX 开发阶段免登录时回退的默认管理员（Flyway 种子账号）。 */
    Optional<AppUser> findFirstByAdminTrue();
}

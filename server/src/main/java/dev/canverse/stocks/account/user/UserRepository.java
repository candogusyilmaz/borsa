package dev.canverse.stocks.account.user;

import java.util.Optional;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public interface UserRepository extends JpaRepository<User, Long> {
    @Cacheable(value = "userCacheByEmail", key = "#email", unless = "#result == null")
    @Query("select u from User u where lower(u.email) = lower(:email)")
    @EntityGraph(attributePaths = {"userRoles.role.rolePermissions.permission"})
    Optional<User> findByEmailIncludePermissions(String email);

    boolean existsByEmailIgnoreCase(String email);

    @Modifying
    @Transactional
    @Query("update User u set u.lastLoginAt = CURRENT_TIMESTAMP where u.id = :id")
    void updateLastLoginAtById(Long id);
}

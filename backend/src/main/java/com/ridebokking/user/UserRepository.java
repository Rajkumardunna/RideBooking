package com.ridebokking.user;

import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByPhone(String phone);
    Optional<User> findByEmailIgnoreCase(String email);
    Optional<User> findByReferralCode(String code);
    boolean existsByPhone(String phone);

    @Query("""
        select u from User u
        where (:q is null or lower(u.fullName) like lower(concat('%', cast(:q as string), '%')) or u.phone like concat('%', cast(:q as string), '%'))
          and (:status is null or u.status = :status)
          and (:role is null or :role member of u.roles)
        order by u.createdAt desc
        """)
    Page<User> search(@Param("q") String q, @Param("status") String status, @Param("role") Role role, Pageable pageable);

    long countByStatus(String status);
}

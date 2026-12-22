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

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    Optional<User> lockById(@Param("id") Long id);

    /** True when any user (any status) has the role. Used by the one-time Super Admin bootstrap. */
    @Query("select count(u) > 0 from User u where :role member of u.roles")
    boolean existsWithRole(@Param("role") Role role);

    @Query("""
        select u from User u
        where (:q is null or lower(u.fullName) like lower(concat('%', cast(:q as string), '%')) or u.phone like concat('%', cast(:q as string), '%'))
          and (:status is null or u.status = :status)
          and (:role is null or :role member of u.roles)
          and (:hideSuperAdmins = false or com.ridebokking.user.Role.SUPER_ADMIN not member of u.roles)
        order by u.createdAt desc
        """)
    Page<User> search(@Param("q") String q, @Param("status") String status, @Param("role") Role role,
                      @Param("hideSuperAdmins") boolean hideSuperAdmins, Pageable pageable);

    /** Admin accounts only (Super Admin, City Admin, Support Admin), for Admin User Management. */
    @Query("""
        select u from User u
        where (com.ridebokking.user.Role.SUPER_ADMIN member of u.roles
               or com.ridebokking.user.Role.CITY_ADMIN member of u.roles
               or com.ridebokking.user.Role.SUPPORT_ADMIN member of u.roles)
          and (:q is null or lower(u.fullName) like lower(concat('%', cast(:q as string), '%')) or u.phone like concat('%', cast(:q as string), '%'))
          and (:status is null or u.status = :status)
          and (:role is null or :role member of u.roles)
        order by u.createdAt desc
        """)
    Page<User> searchStaff(@Param("q") String q, @Param("status") String status, @Param("role") Role role, Pageable pageable);

    /** People linked to the given cities: drivers registered there and customers or drivers of LocalRide rides there (City Admin view). */
    String CITY_LINK = """
        (u.id in (select dp.user_id from driver_profiles dp where dp.city_id in (:cities))
          or u.id in (select lr.customer_user_id from local_rides lr where lr.city_id in (:cities))
          or u.id in (select lr.driver_user_id from local_rides lr where lr.city_id in (:cities) and lr.driver_user_id is not null))
        """;
    String IN_CITIES = CITY_LINK + """
          and (cast(:q as text) is null or lower(u.full_name) like lower(concat('%', cast(:q as text), '%')) or u.phone like concat('%', cast(:q as text), '%'))
          and (cast(:status as text) is null or u.status = cast(:status as text))
          and (cast(:role as text) is null or exists (select 1 from user_roles r where r.user_id = u.id and r.role = cast(:role as text)))
          and not exists (select 1 from user_roles sr where sr.user_id = u.id and sr.role = 'SUPER_ADMIN')
        """;

    @Query(value = "select u.* from users u where " + IN_CITIES + " order by u.created_at desc",
           countQuery = "select count(*) from users u where " + IN_CITIES, nativeQuery = true)
    Page<User> searchInCities(@Param("cities") java.util.List<Long> cities, @Param("q") String q, @Param("status") String status,
                              @Param("role") String role, Pageable pageable);

    @Query(value = "select count(*) > 0 from users u where u.id = :id and " + CITY_LINK, nativeQuery = true)
    boolean isInCities(@Param("id") Long id, @Param("cities") java.util.List<Long> cities);

    long countByStatus(String status);

    @org.springframework.data.jpa.repository.Modifying
    @Query("update User u set u.failedLoginCount = 0, u.loginLockedUntil = null where u.failedLoginCount <> 0 or u.loginLockedUntil is not null")
    int clearLoginLocks();
}

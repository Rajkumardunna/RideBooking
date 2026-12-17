package com.ridebokking.geo;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public final class GeoRepositories {
    private GeoRepositories() {}

    public interface CityRepository extends JpaRepository<City, Long> {
        List<City> findByActiveTrueOrderByNameAsc();
        List<City> findAllByOrderByNameAsc();
        Optional<City> findByCodeIgnoreCase(String code);
        List<City> findByActiveTrueAndPopularTrueOrderByNameAsc();
        List<City> findByActiveTrueAndNameContainingIgnoreCaseOrderByNameAsc(String q);
        List<City> findByNameIgnoreCase(String name);
    }

    public interface ServiceAreaRepository extends JpaRepository<ServiceArea, Long> {
        List<ServiceArea> findByCityIdAndActiveTrue(Long cityId);
        List<ServiceArea> findByActiveTrue();
        List<ServiceArea> findByCityIdOrderByNameAsc(Long cityId);
    }

    public interface AdminCityScopeRepository extends org.springframework.data.repository.Repository<City, Long> {
        @Query(value = "select city_id from admin_city_scopes where user_id = :userId", nativeQuery = true)
        List<Long> cityIdsFor(Long userId);

        @org.springframework.data.jpa.repository.Modifying
        @Query(value = "delete from admin_city_scopes where user_id = :userId", nativeQuery = true)
        void clear(Long userId);

        @org.springframework.data.jpa.repository.Modifying
        @Query(value = "insert into admin_city_scopes(user_id, city_id) values (:userId, :cityId) on conflict do nothing", nativeQuery = true)
        void add(Long userId, Long cityId);
    }
}

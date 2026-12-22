package com.ridebokking.common.settings;

import java.util.List;
import java.math.BigDecimal;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface SystemSettingRepository extends JpaRepository<SystemSetting, String> {
    List<SystemSetting> findAllByOrderByCategoryAscKeyAsc();
    List<SystemSetting> findByCategoryOrderByKeyAsc(String category);

    @Query(value = "select value from system_settings where setting_key = :key", nativeQuery = true)
    String currentValue(String key);

    @Query(value = "select value from system_settings where setting_key = :key for update", nativeQuery = true)
    String lockedValue(String key);

    @Modifying
    @Query(value = "update system_settings set value = cast(greatest(cast(value as numeric) + :delta, 0) as varchar), updated_at = now() where setting_key = :key", nativeQuery = true)
    int add(String key, BigDecimal delta);
}

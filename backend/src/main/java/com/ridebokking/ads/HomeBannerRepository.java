package com.ridebokking.ads;

import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface HomeBannerRepository extends JpaRepository<HomeBanner, Long> {
    List<HomeBanner> findAllByOrderBySortOrderAscIdDesc();

    @Query("select b from HomeBanner b where b.active = true and b.validFrom <= :now and b.validTo > :now order by b.sortOrder asc, b.id desc")
    List<HomeBanner> live(Instant now);

    @Modifying
    @Query("update HomeBanner b set b.clickCount = b.clickCount + 1 where b.id = :id and b.active = true")
    int countClick(Long id);

    @Modifying
    @Query("update HomeBanner b set b.viewCount = b.viewCount + 1 where b.id in :ids")
    int countViews(java.util.Collection<Long> ids);
}

package com.ridebokking.ads;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public final class AdRepositories {
    private AdRepositories() {}

    public interface AdPlanRepository extends JpaRepository<AdPlan, Long> {
        List<AdPlan> findAllByOrderBySortOrderAscIdAsc();
        List<AdPlan> findByActiveTrueOrderBySortOrderAscIdAsc();
    }

    public interface AdvertiserAdRepository extends JpaRepository<AdvertiserAd, Long> {
        List<AdvertiserAd> findByUserIdOrderByIdDesc(Long userId);
        List<AdvertiserAd> findTop300ByOrderByIdDesc();
        List<AdvertiserAd> findByPaymentStatusInOrderByIdAsc(Collection<String> statuses);
        long countByPaymentStatus(String status);
        long countByEditStatus(String editStatus);
        long countByPaymentStatusAndReviewStatus(String paymentStatus, String reviewStatus);
    }
}

package com.ridebokking.sitecontent;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SiteContentRepository extends JpaRepository<SiteContent, Long> {
    List<SiteContent> findByLangInOrderByKeyAsc(List<String> langs);
    Optional<SiteContent> findByKeyAndLang(String key, String lang);
}

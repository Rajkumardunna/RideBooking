package com.ridebokking.i18n;

import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public final class I18nRepositories {
    private I18nRepositories() {}

    public interface LanguageRepository extends JpaRepository<Language, String> {
        List<Language> findAllByOrderBySortOrderAsc();
        List<Language> findByEnabledTrueOrderBySortOrderAsc();
        Optional<Language> findFirstByIsDefaultTrue();
    }

    public interface TranslationRepository extends JpaRepository<Translation, Long> {
        Optional<Translation> findByLanguageCodeAndMsgKey(String languageCode, String msgKey);
        List<Translation> findByLanguageCodeAndPublishedTrue(String languageCode);
        List<Translation> findByLanguageCodeOrderByMsgKeyAsc(String languageCode);
        List<Translation> findByLanguageCodeAndDraftValueIsNotNull(String languageCode);

        @Query("""
            select t from Translation t where t.languageCode = :lang
              and (:q is null or lower(t.msgKey) like lower(concat('%', cast(:q as string), '%'))
                   or lower(t.value) like lower(concat('%', cast(:q as string), '%')))
            order by t.msgKey
            """)
        Page<Translation> search(String lang, String q, Pageable p);
    }
}

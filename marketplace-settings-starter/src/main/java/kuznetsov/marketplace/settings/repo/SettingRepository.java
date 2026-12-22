package kuznetsov.marketplace.settings.repo;

import kuznetsov.marketplace.settings.domain.Setting;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

@Repository
public interface SettingRepository extends JpaRepository<Setting, String> {

    @Query("SELECT s FROM Setting s ORDER BY s.code DESC")
    Page<Setting> findAll(Pageable page);

}

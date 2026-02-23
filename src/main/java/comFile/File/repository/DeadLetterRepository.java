package comFile.File.repository;

import comFile.File.entity.DeadLetterEntry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface DeadLetterRepository extends JpaRepository<DeadLetterEntry, Long> {
    List<DeadLetterEntry> findByRetryCountLessThan(int maxRetries);
    List<DeadLetterEntry> findByRetryCountLessThanOrderByCreatedAtAsc(int maxRetries);
}

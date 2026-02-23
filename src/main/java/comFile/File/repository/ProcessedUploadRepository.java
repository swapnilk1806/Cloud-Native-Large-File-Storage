package comFile.File.repository;

import comFile.File.entity.ProcessedUpload;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ProcessedUploadRepository extends JpaRepository<ProcessedUpload, String> {
    boolean existsByUploadId(String uploadId);
}

package comFile.File.repository;

import comFile.File.entity.FileChunk;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface FileChunkRepository extends JpaRepository<FileChunk, Long> {
    List<FileChunk> findByUploadId(String uploadId);
    void deleteByUploadId(String uploadId);
    long countByUploadId(String uploadId);
}

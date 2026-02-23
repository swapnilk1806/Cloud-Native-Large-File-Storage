package comFile.File.repository;

import comFile.File.entity.FileEntity;
import comFile.File.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface FileRepository extends JpaRepository<FileEntity, Long> {
    List<FileEntity> findByUserAndFolder(User user, Folder folder);
    Optional<FileEntity> findByPublicId(UUID publicId);
    Optional<FileEntity> findByShareToken(String shareToken);
    List<FileEntity> findByUserAndPublicIdIn(User user, List<UUID> publicIds);
    List<FileEntity> findByUser(User user);
    boolean existsByPublicId(UUID publicId);
}

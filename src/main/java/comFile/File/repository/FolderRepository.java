package comFile.File.repository;

import comFile.File.entity.Folder;
import comFile.File.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface FolderRepository extends JpaRepository<Folder, Long> {
    List<Folder> findByUserAndParent(User user, Folder parent);
    Optional<Folder> findByUserAndId(User user, Long id);
    List<Folder> findByUser(User user);
    boolean existsByUserAndNameAndParent(User user, String name, Folder parent);
}

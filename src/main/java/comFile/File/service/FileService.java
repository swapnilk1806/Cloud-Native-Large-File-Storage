package comFile.File.service;

import comFile.File.entity.*;
import comFile.File.repository.*;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import jakarta.annotation.PostConstruct;
import java.io.*;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

@Service
public class FileService {
    private final FileRepository fileRepository;
    private final UserRepository userRepository;
    private final FolderRepository folderRepository;
    private final FileChunkRepository fileChunkRepository;
    private final ProcessedUploadRepository processedUploadRepo;
    private final DistributedLockService lockService;
    private final DeadLetterService deadLetterService;
    private final MetricsService metricsService;
    
    private final Path storagePath = Paths.get(System.getProperty("user.home"), "cloudstorage", "uploads");
    private final long MAX_STORAGE = 5L * 1024 * 1024 * 1024; // 5 GB
    private final Executor mergeExecutor = Executors.newFixedThreadPool(Runtime.getRuntime().availableProcessors());

    public FileService(FileRepository fileRepository,
                       UserRepository userRepository,
                       FolderRepository folderRepository,
                       FileChunkRepository fileChunkRepository,
                       ProcessedUploadRepository processedUploadRepo,
                       DistributedLockService lockService,
                       DeadLetterService deadLetterService,
                       MetricsService metricsService) {
        this.fileRepository = fileRepository;
        this.userRepository = userRepository;
        this.folderRepository = folderRepository;
        this.fileChunkRepository = fileChunkRepository;
        this.processedUploadRepo = processedUploadRepo;
        this.lockService = lockService;
        this.deadLetterService = deadLetterService;
        this.metricsService = metricsService;
    }

    @PostConstruct
    public void init() throws IOException {
        Files.createDirectories(storagePath);
        Files.createDirectories(storagePath.resolve("profilepics"));
    }

    public Path getStoragePath() { return storagePath; }

    public FileEntity uploadFile(MultipartFile multipartFile, User user, Long folderId) throws IOException {
        if (multipartFile.isEmpty()) throw new RuntimeException("Empty file");
        if (user.getTotalStorageUsed() + multipartFile.getSize() > MAX_STORAGE)
            throw new RuntimeException("Storage limit exceeded");

        Folder folder = null;
        if (folderId != null && folderId > 0) {
            folder = folderRepository.findByUserAndId(user, folderId)
                    .orElseThrow(() -> new RuntimeException("Folder not found"));
        }

        String originalName = multipartFile.getOriginalFilename();
        String safeName = (originalName == null) ? "unknown" : originalName.replaceAll("[^a-zA-Z0-9.-]", "_");
        String storedName = UUID.randomUUID() + "_" + safeName;
        Path target = storagePath.resolve(storedName);
        Files.copy(multipartFile.getInputStream(), target, StandardCopyOption.REPLACE_EXISTING);

        FileEntity file = new FileEntity(originalName, storedName, multipartFile.getSize(),
                LocalDateTime.now(), "UPLOADED", user, folder);
        file = fileRepository.save(file);
        user.setTotalStorageUsed(user.getTotalStorageUsed() + file.getSize());
        userRepository.save(user);
        processFileAsync(file.getId());
        return file;
    }

    @Async
    public CompletableFuture<Void> processFileAsync(Long fileId) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                FileEntity file = fileRepository.findById(fileId).orElseThrow();
                file.setStatus("PROCESSING");
                fileRepository.save(file);
                Thread.sleep(5000);
                file.setStatus("COMPLETED");
                fileRepository.save(file);
            } catch (Exception ignored) {}
            return null;
        });
    }

    public void deleteFile(UUID publicId, User user) throws IOException {
        FileEntity file = fileRepository.findByPublicId(publicId)
                .orElseThrow(() -> new RuntimeException("File not found"));
        if (!file.getUser().getId().equals(user.getId())) throw new RuntimeException("Access denied");
        Path filePath = storagePath.resolve(file.getStoredFilename());
        Files.deleteIfExists(filePath);
        user.setTotalStorageUsed(user.getTotalStorageUsed() - file.getSize());
        userRepository.save(user);
        fileRepository.delete(file);
    }

    public String generateShareToken(UUID publicId, User user) {
        FileEntity file = fileRepository.findByPublicId(publicId)
                .orElseThrow(() -> new RuntimeException("File not found"));
        if (!file.getUser().getId().equals(user.getId())) throw new RuntimeException("Access denied");
        if (file.getShareToken() == null) {
            file.setShareToken(UUID.randomUUID().toString());
            fileRepository.save(file);
        }
        return file.getShareToken();
    }

    public Path getFilePath(String storedFilename) {
        return storagePath.resolve(storedFilename);
    }

    public String saveProfilePicture(MultipartFile file, User user) throws IOException {
        Path profilePicsDir = storagePath.resolve("profilepics");
        Files.createDirectories(profilePicsDir);
        String ext = "";
        String original = file.getOriginalFilename();
        if (original != null && original.contains(".")) ext = original.substring(original.lastIndexOf("."));
        String storedName = "profile_" + user.getId() + "_" + UUID.randomUUID() + ext;
        Path target = profilePicsDir.resolve(storedName);
        Files.copy(file.getInputStream(), target, StandardCopyOption.REPLACE_EXISTING);

        if (user.getProfilePicturePath() != null) {
            Path old = storagePath.resolve(user.getProfilePicturePath());
            Files.deleteIfExists(old);
        }
        user.setProfilePicturePath("profilepics/" + storedName);
        userRepository.save(user);
        return storedName;
    }

    public Folder createFolder(String name, User user, Long parentId) {
        Folder parent = null;
        if (parentId != null && parentId > 0) {
            parent = folderRepository.findByUserAndId(user, parentId)
                    .orElseThrow(() -> new RuntimeException("Parent folder not found"));
        }
        if (folderRepository.existsByUserAndNameAndParent(user, name, parent)) {
            throw new RuntimeException("Folder with this name already exists");
        }
        Folder folder = new Folder(name, user, parent);
        return folderRepository.save(folder);
    }

    public void deleteFolder(Folder folder, User user) throws IOException {
        if (!folder.getUser().getId().equals(user.getId())) throw new RuntimeException("Access denied");
        List<FileEntity> files = fileRepository.findByUserAndFolder(user, folder);
        for (FileEntity f : files) deleteFile(f.getPublicId(), user);
        folderRepository.delete(folder);
    }

    public List<Folder> getUserFolders(User user, Long parentId) {
        Folder parent = (parentId != null && parentId > 0) ?
                folderRepository.findByUserAndId(user, parentId).orElse(null) : null;
        return folderRepository.findByUserAndParent(user, parent);
    }

    public List<FileEntity> getUserFiles(User user, Long folderId) {
        Folder folder = (folderId != null && folderId > 0) ?
                folderRepository.findByUserAndId(user, folderId).orElse(null) : null;
        return fileRepository.findByUserAndFolder(user, folder);
    }

    public File createZipFromFiles(List<FileEntity> files, String zipName) throws IOException {
        Path zipPath = Files.createTempFile("share-", ".zip");
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(zipPath.toFile()))) {
            for (FileEntity file : files) {
                Path filePath = storagePath.resolve(file.getStoredFilename());
                ZipEntry entry = new ZipEntry(file.getOriginalFilename());
                zos.putNextEntry(entry);
                Files.copy(filePath, zos);
                zos.closeEntry();
            }
        }
        return zipPath.toFile();
    }

    @Async
    public CompletableFuture<Void> mergeChunksAsync(UUID fileId, String uploadId, int totalChunks, User user, String originalName) {
        return CompletableFuture.supplyAsync(() -> {
            if (processedUploadRepo.existsById(uploadId)) {
                throw new RuntimeException("Upload already processed");
            }
            String lockKey = "file:merge:" + fileId;
            if (!lockService.tryLock(lockKey, 10, 30, TimeUnit.SECONDS)) {
                throw new RuntimeException("Could not acquire lock for file " + fileId);
            }
            try {
                Path chunkDir = storagePath.resolve("chunks").resolve(uploadId);
                Path mergedFile = storagePath.resolve(fileId + "_" + UUID.randomUUID() + ".dat");

                List<Integer> chunkNumbers = IntStream.range(0, totalChunks).boxed().collect(Collectors.toList());
                try (FileChannel out = FileChannel.open(mergedFile, StandardOpenOption.CREATE, StandardOpenOption.WRITE)) {
                    chunkNumbers.parallelStream().forEach(chunkNum -> {
                        Path chunkPath = chunkDir.resolve("chunk_" + chunkNum);
                        try (FileChannel in = FileChannel.open(chunkPath, StandardOpenOption.READ)) {
                            long position = chunkNum * (long) 10 * 1024 * 1024; // simplified; in real app compute from metadata
                            in.transferTo(0, in.size(), out);
                        } catch (IOException e) {
                            throw new RuntimeException("Failed to merge chunk " + chunkNum, e);
                        }
                    });
                }
                Files.walk(chunkDir).sorted(Comparator.reverseOrder()).map(Path::toFile).forEach(File::delete);
                Files.deleteIfExists(chunkDir);

                FileEntity fileEntity = new FileEntity(originalName, mergedFile.getFileName().toString(),
                        Files.size(mergedFile), LocalDateTime.now(), "COMPLETED", user, null);
                fileRepository.save(fileEntity);

                ProcessedUpload processed = new ProcessedUpload();
                processed.setUploadId(uploadId);
                processed.setFileId(fileEntity.getPublicId());
                processed.setProcessedAt(LocalDateTime.now());
                processedUploadRepo.save(processed);

                user.setTotalStorageUsed(user.getTotalStorageUsed() + fileEntity.getSize());
                userRepository.save(user);

                metricsService.recordUpload();

            } catch (Exception e) {
                deadLetterService.push(fileId, uploadId, "Merge failed", e);
                throw new RuntimeException(e);
            } finally {
                lockService.unlock(lockKey);
            }
            return null;
        }, mergeExecutor);
    }
}

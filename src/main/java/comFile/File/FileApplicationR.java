package comFile.File;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.HeadersConfigurer;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.stereotype.Controller;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import jakarta.annotation.PostConstruct;
import jakarta.persistence.*;
import jakarta.servlet.http.HttpSession;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;

import java.io.*;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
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

// ---------- Repository Interfaces ----------
interface UserRepository extends JpaRepository<FileApplication.User, Long> {
	Optional<FileApplication.User> findByUsername(String username);
	Optional<FileApplication.User> findByEmail(String email);
}

interface FolderRepository extends JpaRepository<FileApplication.Folder, Long> {
	List<FileApplication.Folder> findByUserAndParent(FileApplication.User user, FileApplication.Folder parent);
	Optional<FileApplication.Folder> findByUserAndId(FileApplication.User user, Long id);
}

interface FileRepository extends JpaRepository<FileApplication.FileEntity, Long> {
	List<FileApplication.FileEntity> findByUserAndFolder(FileApplication.User user, FileApplication.Folder folder);
	Optional<FileApplication.FileEntity> findByPublicId(UUID publicId);
	Optional<FileApplication.FileEntity> findByShareToken(String shareToken);
	List<FileApplication.FileEntity> findByUserAndPublicIdIn(FileApplication.User user, List<UUID> publicIds);
}

interface FileChunkRepository extends JpaRepository<FileApplication.FileChunk, Long> {
	List<FileApplication.FileChunk> findByUploadId(String uploadId);
	void deleteByUploadId(String uploadId);
}

interface DeadLetterRepository extends JpaRepository<FileApplication.DeadLetterEntry, Long> {
	List<FileApplication.DeadLetterEntry> findByRetryCountLessThan(int maxRetries);
}

interface ProcessedUploadRepository extends JpaRepository<FileApplication.ProcessedUpload, String> {
}

// ---------- Main Application ----------
@SpringBootApplication
@EnableAsync
@EnableScheduling
public class FileApplication {

	public static void main(String[] args) {
		SpringApplication.run(FileApplication.class, args);
	}

	// -------------------- Entities --------------------
	@Entity
	@Table(name = "users")
	public static class User {
		@Id @GeneratedValue(strategy = GenerationType.IDENTITY)
		private Long id;
		@Column(unique = true, nullable = false)
		private String username;
		@Column(nullable = false)
		private String fullName;
		@Column(unique = true, nullable = false)
		private String email;
		private String phone;
		@Column(nullable = false)
		private String passwordHash;
		private Long totalStorageUsed = 0L;
		private String profilePicturePath;

		public User() {}
		public User(String username, String fullName, String email, String phone, String passwordHash) {
			this.username = username;
			this.fullName = fullName;
			this.email = email;
			this.phone = phone;
			this.passwordHash = passwordHash;
		}

		public Long getId() { return id; }
		public void setId(Long id) { this.id = id; }
		public String getUsername() { return username; }
		public void setUsername(String username) { this.username = username; }
		public String getFullName() { return fullName; }
		public void setFullName(String fullName) { this.fullName = fullName; }
		public String getEmail() { return email; }
		public void setEmail(String email) { this.email = email; }
		public String getPhone() { return phone; }
		public void setPhone(String phone) { this.phone = phone; }
		public String getPasswordHash() { return passwordHash; }
		public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }
		public Long getTotalStorageUsed() { return totalStorageUsed; }
		public void setTotalStorageUsed(Long totalStorageUsed) { this.totalStorageUsed = totalStorageUsed; }
		public String getProfilePicturePath() { return profilePicturePath; }
		public void setProfilePicturePath(String profilePicturePath) { this.profilePicturePath = profilePicturePath; }
	}

	@Entity
	@Table(name = "folders")
	public static class Folder {
		@Id @GeneratedValue(strategy = GenerationType.IDENTITY)
		private Long id;
		@Column(nullable = false)
		private String name;
		@ManyToOne(fetch = FetchType.LAZY)
		@JoinColumn(name = "user_id", nullable = false)
		private User user;
		@ManyToOne(fetch = FetchType.LAZY)
		@JoinColumn(name = "parent_id")
		private Folder parent;
		@OneToMany(mappedBy = "parent", cascade = CascadeType.REMOVE)
		private List<Folder> subFolders;
		@Column(nullable = false)
		private LocalDateTime createdAt;

		public Folder() {}
		public Folder(String name, User user, Folder parent) {
			this.name = name;
			this.user = user;
			this.parent = parent;
			this.createdAt = LocalDateTime.now();
		}

		public Long getId() { return id; }
		public void setId(Long id) { this.id = id; }
		public String getName() { return name; }
		public void setName(String name) { this.name = name; }
		public User getUser() { return user; }
		public void setUser(User user) { this.user = user; }
		public Folder getParent() { return parent; }
		public void setParent(Folder parent) { this.parent = parent; }
		public List<Folder> getSubFolders() { return subFolders; }
		public void setSubFolders(List<Folder> subFolders) { this.subFolders = subFolders; }
		public LocalDateTime getCreatedAt() { return createdAt; }
		public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
	}

	@Entity
	@Table(name = "files")
	public static class FileEntity {
		@Id @GeneratedValue(strategy = GenerationType.IDENTITY)
		private Long id;
		@Column(unique = true, nullable = false)
		private UUID publicId = UUID.randomUUID();
		private String originalFilename;
		private String storedFilename;
		private Long size;
		private LocalDateTime uploadTime;
		private String status; // UPLOADED, PROCESSING, COMPLETED
		private String shareToken;
		@ManyToOne(fetch = FetchType.LAZY)
		@JoinColumn(name = "user_id", nullable = false)
		private User user;
		@ManyToOne(fetch = FetchType.LAZY)
		@JoinColumn(name = "folder_id")
		private Folder folder;

		public FileEntity() {}
		public FileEntity(String originalFilename, String storedFilename, Long size, LocalDateTime uploadTime, String status, User user, Folder folder) {
			this.originalFilename = originalFilename;
			this.storedFilename = storedFilename;
			this.size = size;
			this.uploadTime = uploadTime;
			this.status = status;
			this.user = user;
			this.folder = folder;
		}

		public Long getId() { return id; }
		public void setId(Long id) { this.id = id; }
		public UUID getPublicId() { return publicId; }
		public void setPublicId(UUID publicId) { this.publicId = publicId; }
		public String getOriginalFilename() { return originalFilename; }
		public void setOriginalFilename(String originalFilename) { this.originalFilename = originalFilename; }
		public String getStoredFilename() { return storedFilename; }
		public void setStoredFilename(String storedFilename) { this.storedFilename = storedFilename; }
		public Long getSize() { return size; }
		public void setSize(Long size) { this.size = size; }
		public LocalDateTime getUploadTime() { return uploadTime; }
		public void setUploadTime(LocalDateTime uploadTime) { this.uploadTime = uploadTime; }
		public String getStatus() { return status; }
		public void setStatus(String status) { this.status = status; }
		public String getShareToken() { return shareToken; }
		public void setShareToken(String shareToken) { this.shareToken = shareToken; }
		public User getUser() { return user; }
		public void setUser(User user) { this.user = user; }
		public Folder getFolder() { return folder; }
		public void setFolder(Folder folder) { this.folder = folder; }
	}

	@Entity
	@Table(name = "file_chunks")
	public static class FileChunk {
		@Id @GeneratedValue(strategy = GenerationType.IDENTITY)
		private Long id;
		private UUID fileId;
		private int chunkNumber;
		private int totalChunks;
		private String storedChunkName;
		private Long size;
		private LocalDateTime uploadedAt;
		private String uploadId;

		public FileChunk() {}

		public Long getId() { return id; }
		public void setId(Long id) { this.id = id; }
		public UUID getFileId() { return fileId; }
		public void setFileId(UUID fileId) { this.fileId = fileId; }
		public int getChunkNumber() { return chunkNumber; }
		public void setChunkNumber(int chunkNumber) { this.chunkNumber = chunkNumber; }
		public int getTotalChunks() { return totalChunks; }
		public void setTotalChunks(int totalChunks) { this.totalChunks = totalChunks; }
		public String getStoredChunkName() { return storedChunkName; }
		public void setStoredChunkName(String storedChunkName) { this.storedChunkName = storedChunkName; }
		public Long getSize() { return size; }
		public void setSize(Long size) { this.size = size; }
		public LocalDateTime getUploadedAt() { return uploadedAt; }
		public void setUploadedAt(LocalDateTime uploadedAt) { this.uploadedAt = uploadedAt; }
		public String getUploadId() { return uploadId; }
		public void setUploadId(String uploadId) { this.uploadId = uploadId; }
	}

	@Entity
	@Table(name = "dead_letter_queue")
	public static class DeadLetterEntry {
		@Id @GeneratedValue(strategy = GenerationType.IDENTITY)
		private Long id;
		private UUID fileId;
		private String uploadId;
		private String reason;
		@Column(length = 5000)
		private String stackTrace;
		private int retryCount;
		private LocalDateTime lastAttempt;
		private LocalDateTime createdAt;

		public Long getId() { return id; }
		public void setId(Long id) { this.id = id; }
		public UUID getFileId() { return fileId; }
		public void setFileId(UUID fileId) { this.fileId = fileId; }
		public String getUploadId() { return uploadId; }
		public void setUploadId(String uploadId) { this.uploadId = uploadId; }
		public String getReason() { return reason; }
		public void setReason(String reason) { this.reason = reason; }
		public String getStackTrace() { return stackTrace; }
		public void setStackTrace(String stackTrace) { this.stackTrace = stackTrace; }
		public int getRetryCount() { return retryCount; }
		public void setRetryCount(int retryCount) { this.retryCount = retryCount; }
		public LocalDateTime getLastAttempt() { return lastAttempt; }
		public void setLastAttempt(LocalDateTime lastAttempt) { this.lastAttempt = lastAttempt; }
		public LocalDateTime getCreatedAt() { return createdAt; }
		public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
	}

	@Entity
	@Table(name = "processed_uploads")
	public static class ProcessedUpload {
		@Id
		private String uploadId;
		private UUID fileId;
		private LocalDateTime processedAt;

		public String getUploadId() { return uploadId; }
		public void setUploadId(String uploadId) { this.uploadId = uploadId; }
		public UUID getFileId() { return fileId; }
		public void setFileId(UUID fileId) { this.fileId = fileId; }
		public LocalDateTime getProcessedAt() { return processedAt; }
		public void setProcessedAt(LocalDateTime processedAt) { this.processedAt = processedAt; }
	}

	// -------------------- Service Layer --------------------
	@Service
	public static class FileService {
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

	@Service
	public static class DistributedLockService {
		private final RedissonClient redisson;

		public DistributedLockService(RedissonClient redisson) {
			this.redisson = redisson;
		}

		public boolean tryLock(String lockKey, long waitTime, long leaseTime, TimeUnit unit) {
			RLock lock = redisson.getLock(lockKey);
			try {
				return lock.tryLock(waitTime, leaseTime, unit);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				return false;
			}
		}

		public void unlock(String lockKey) {
			RLock lock = redisson.getLock(lockKey);
			if (lock.isHeldByCurrentThread()) {
				lock.unlock();
			}
		}
	}

	@Service
	public static class DeadLetterService {
		private final DeadLetterRepository dlqRepo;

		public DeadLetterService(DeadLetterRepository dlqRepo) {
			this.dlqRepo = dlqRepo;
		}

		public void push(UUID fileId, String uploadId, String reason, Exception e) {
			DeadLetterEntry entry = new DeadLetterEntry();
			entry.setFileId(fileId);
			entry.setUploadId(uploadId);
			entry.setReason(reason);
			entry.setStackTrace(ExceptionUtils.getStackTrace(e));
			entry.setRetryCount(0);
			entry.setCreatedAt(LocalDateTime.now());
			dlqRepo.save(entry);
		}

		@Scheduled(fixedDelay = 3600000) // 1 hour
		public void retryFailed() {
			List<DeadLetterEntry> entries = dlqRepo.findByRetryCountLessThan(5);
			for (DeadLetterEntry entry : entries) {
				try {
					// In a real system, attempt reprocessing logic here
					dlqRepo.delete(entry);
				} catch (Exception e) {
					entry.setRetryCount(entry.getRetryCount() + 1);
					entry.setLastAttempt(LocalDateTime.now());
					dlqRepo.save(entry);
				}
			}
		}
	}

	@Service
	public static class MetricsService {
		private final MeterRegistry meterRegistry;
		private final Counter uploadCounter;
		private final Timer uploadTimer;

		public MetricsService(MeterRegistry meterRegistry) {
			this.meterRegistry = meterRegistry;
			this.uploadCounter = Counter.builder("files.uploaded.total")
					.description("Total files uploaded")
					.register(meterRegistry);
			this.uploadTimer = Timer.builder("files.upload.duration")
					.description("Time to upload and process file")
					.register(meterRegistry);
		}

		public void recordUpload() {
			uploadCounter.increment();
		}

		public <T> T recordUploadTime(Supplier<T> supplier) {
			return uploadTimer.record(supplier);
		}
	}

	// -------------------- Security Configuration --------------------
	@Configuration
	@EnableWebSecurity
	public static class SecurityConfig {
		private final UserRepository userRepo;

		public SecurityConfig(UserRepository userRepo) {
			this.userRepo = userRepo;
		}

		@Bean
		public PasswordEncoder passwordEncoder() {
			return new BCryptPasswordEncoder();
		}

		@Bean
		public UserDetailsService userDetailsService() {
			return username -> {
				User user = userRepo.findByUsername(username)
						.orElseThrow(() -> new UsernameNotFoundException("User not found"));
				return org.springframework.security.core.userdetails.User.builder()
						.username(user.getUsername())
						.password(user.getPasswordHash())
						.roles("USER").build();
			};
		}

		@Bean
		public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
			http
					.authorizeHttpRequests(auth -> auth
							.requestMatchers("/", "/login", "/register", "/h2-console/**", "/profile-pic/**", "/shared/**", "/shared-zip/**").permitAll()
							.anyRequest().authenticated()
					)
					.formLogin(form -> form
							.loginPage("/login")
							.successHandler((request, response, authentication) -> {
								String username = authentication.getName();
								User user = userRepo.findByUsername(username)
										.orElseThrow(() -> new RuntimeException("User not found after login"));
								request.getSession().setAttribute("userId", user.getId());
								response.sendRedirect("/home");
							})
					)
					.logout(logout -> logout.logoutSuccessUrl("/"))
					.csrf(csrf -> csrf.disable())
					.headers(headers -> headers.frameOptions(HeadersConfigurer.FrameOptionsConfig::disable));
			return http.build();
		}
	}

	// -------------------- Controllers --------------------
	@Controller
	public static class AuthController {
		private final UserRepository userRepo;
		private final PasswordEncoder passwordEncoder;

		public AuthController(UserRepository userRepo, PasswordEncoder passwordEncoder) {
			this.userRepo = userRepo;
			this.passwordEncoder = passwordEncoder;
		}

		@GetMapping("/login")
		@ResponseBody public String loginPage() { return LOGIN_PAGE; }

		@GetMapping("/register")
		@ResponseBody public String registerPage() { return REGISTER_PAGE; }

		@PostMapping("/register")
		public String register(@RequestParam String username, @RequestParam String fullName,
							   @RequestParam String email, @RequestParam String phone,
							   @RequestParam String password, RedirectAttributes ra) {
			if (userRepo.findByUsername(username).isPresent()) {
				ra.addFlashAttribute("error", "Username taken");
				return "redirect:/register";
			}
			if (userRepo.findByEmail(email).isPresent()) {
				ra.addFlashAttribute("error", "Email already used");
				return "redirect:/register";
			}
			User user = new User(username, fullName, email, phone, passwordEncoder.encode(password));
			userRepo.save(user);
			ra.addFlashAttribute("message", "Registration successful! Please login.");
			return "redirect:/login";
		}

		private static final String LOGIN_PAGE = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="UTF-8"><title>Login</title>
            <style>
                * { margin:0; padding:0; box-sizing:border-box; font-family:'Segoe UI',sans-serif; }
                body { background:linear-gradient(135deg,#667eea 0%,#764ba2 100%); min-height:100vh; display:flex; align-items:center; justify-content:center; padding:20px; }
                .container { max-width:400px; width:100%; background:white; border-radius:20px; box-shadow:0 20px 60px rgba(0,0,0,0.3); overflow:hidden; padding:40px; }
                h1 { color:#667eea; margin-bottom:30px; text-align:center; }
                .form-group { margin-bottom:20px; }
                label { display:block; margin-bottom:5px; color:#555; }
                input { width:100%; padding:10px; border:2px solid #ddd; border-radius:8px; }
                button { width:100%; padding:12px; background:linear-gradient(135deg,#667eea,#764ba2); color:white; border:none; border-radius:8px; font-size:16px; cursor:pointer; }
                button:hover { transform:translateY(-2px); box-shadow:0 5px 15px rgba(102,126,234,0.4); }
                p { text-align:center; margin-top:20px; }
                a { color:#667eea; text-decoration:none; }
                a:hover { text-decoration:underline; }
                .message { background:#d4edda; color:#155724; padding:10px; border-radius:5px; margin-bottom:20px; }
                .error { background:#f8d7da; color:#721c24; padding:10px; border-radius:5px; margin-bottom:20px; }
            </style>
            </head>
            <body>
                <div class="container">
                    <h1>☁️ Cloud File Storage</h1>
                    <div id="message" style="display:none;"></div>
                    <div id="error" style="display:none;"></div>
                    <form action="/login" method="post">
                        <div class="form-group">
                            <label>Username</label>
                            <input type="text" name="username" required>
                        </div>
                        <div class="form-group">
                            <label>Password</label>
                            <input type="password" name="password" required>
                        </div>
                        <button type="submit">Login</button>
                    </form>
                    <p>Don't have an account? <a href="/register">Register</a></p>
                </div>
                <script>
                    const urlParams = new URLSearchParams(window.location.search);
                    if(urlParams.has('registered')) {
                        document.getElementById('message').style.display = 'block';
                        document.getElementById('message').innerText = 'Registration successful! Please login.';
                    }
                    if(urlParams.has('error')) {
                        document.getElementById('error').style.display = 'block';
                        document.getElementById('error').innerText = 'Invalid username or password';
                    }
                </script>
            </body>
            </html>
        """;

		private static final String REGISTER_PAGE = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="UTF-8"><title>Register</title>
            <style>
                * { margin:0; padding:0; box-sizing:border-box; font-family:'Segoe UI',sans-serif; }
                body { background:linear-gradient(135deg,#667eea 0%,#764ba2 100%); min-height:100vh; display:flex; align-items:center; justify-content:center; padding:20px; }
                .container { max-width:500px; width:100%; background:white; border-radius:20px; box-shadow:0 20px 60px rgba(0,0,0,0.3); overflow:hidden; padding:40px; }
                h1 { color:#667eea; margin-bottom:30px; text-align:center; }
                .form-group { margin-bottom:15px; }
                label { display:block; margin-bottom:5px; color:#555; }
                input { width:100%; padding:10px; border:2px solid #ddd; border-radius:8px; }
                button { width:100%; padding:12px; background:linear-gradient(135deg,#667eea,#764ba2); color:white; border:none; border-radius:8px; font-size:16px; cursor:pointer; }
                button:hover { transform:translateY(-2px); box-shadow:0 5px 15px rgba(102,126,234,0.4); }
                p { text-align:center; margin-top:20px; }
                a { color:#667eea; text-decoration:none; }
                a:hover { text-decoration:underline; }
                .error { background:#f8d7da; color:#721c24; padding:10px; border-radius:5px; margin-bottom:20px; }
            </style>
            </head>
            <body>
                <div class="container">
                    <h1>☁️ Cloud File Storage</h1>
                    <div id="error" style="display:none;"></div>
                    <form action="/register" method="post">
                        <div class="form-group">
                            <label>Username</label>
                            <input type="text" name="username" required>
                        </div>
                        <div class="form-group">
                            <label>Full Name</label>
                            <input type="text" name="fullName" required>
                        </div>
                        <div class="form-group">
                            <label>Email</label>
                            <input type="email" name="email" required>
                        </div>
                        <div class="form-group">
                            <label>Phone</label>
                            <input type="tel" name="phone" required>
                        </div>
                        <div class="form-group">
                            <label>Password</label>
                            <input type="password" name="password" required>
                        </div>
                        <button type="submit">Register</button>
                    </form>
                    <p>Already have an account? <a href="/login">Login</a></p>
                </div>
                <script>
                    const urlParams = new URLSearchParams(window.location.search);
                    if(urlParams.has('error')) {
                        document.getElementById('error').style.display = 'block';
                        document.getElementById('error').innerText = decodeURIComponent(urlParams.get('error'));
                    }
                </script>
            </body>
            </html>
        """;
	}

	@Controller
	public static class HomeController {
		private final UserRepository userRepo;
		private final FolderRepository folderRepo;
		private final FileService fileService;
		private final long MAX_STORAGE = 5L * 1024 * 1024 * 1024;

		public HomeController(UserRepository userRepo, FolderRepository folderRepo, FileService fileService) {
			this.userRepo = userRepo;
			this.folderRepo = folderRepo;
			this.fileService = fileService;
		}

		@GetMapping("/")
		public String root() { return "redirect:/home"; }

		@GetMapping("/home")
		@ResponseBody
		public String home(@RequestParam(required = false) Long folder, HttpSession session) {
			User user = getCurrentUser(session);
			if (user == null) return "redirect:/login";

			Long currentFolderId = (folder != null && folder > 0) ? folder : null;
			Folder currentFolder = null;
			if (currentFolderId != null) {
				currentFolder = folderRepo.findByUserAndId(user, currentFolderId).orElse(null);
				if (currentFolder == null) currentFolderId = null;
			}

			long used = user.getTotalStorageUsed();
			double percent = (used * 100.0) / MAX_STORAGE;
			String percentFormatted = String.format("%.1f", percent);
			String usedGB = String.format("%.2f", used / (1024.0 * 1024 * 1024));
			String freeGB = String.format("%.2f", (MAX_STORAGE - used) / (1024.0 * 1024 * 1024));

			List<Folder> folders = fileService.getUserFolders(user, currentFolderId);
			List<FileEntity> files = fileService.getUserFiles(user, currentFolderId);

			StringBuilder folderRows = new StringBuilder();
			for (Folder f : folders) {
				folderRows.append("<tr class='folder-row'>")
						.append("<td>📁 <a href='/home?folder=").append(f.getId()).append("'>").append(escapeHtml(f.getName())).append("</a></td>")
						.append("<td>Folder</td><td>-</td><td>").append(f.getCreatedAt().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)).append("</td><td>-</td>")
						.append("<td><button onclick='deleteFolder(").append(f.getId()).append(")' class='btn-small delete'>Delete</button></td></tr>");
			}

			StringBuilder fileRows = new StringBuilder();
			for (FileEntity f : files) {
				String statusClass = switch (f.getStatus()) {
					case "COMPLETED" -> "badge-completed";
					case "PROCESSING" -> "badge-processing";
					default -> "badge-uploaded";
				};
				String size = f.getSize() < 1024 ? f.getSize() + " B" :
						f.getSize() < 1024*1024 ? String.format("%.2f KB", f.getSize()/1024.0) :
								String.format("%.2f MB", f.getSize()/(1024.0*1024));
				fileRows.append("<tr>")
						.append("<td>").append(escapeHtml(f.getOriginalFilename())).append("</td>")
						.append("<td>File</td><td>").append(size).append("</td>")
						.append("<td>").append(f.getUploadTime().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME)).append("</td>")
						.append("<td><span class='badge ").append(statusClass).append("'>").append(f.getStatus()).append("</span></td>")
						.append("<td><input type='checkbox' class='file-checkbox' value='").append(f.getPublicId()).append("'> ")
						.append("<a href='/download/").append(f.getPublicId()).append("' class='btn-small'>Download</a> ")
						.append("<button onclick='shareFile(\"").append(f.getPublicId()).append("\")' class='btn-small share'>Share</button> ")
						.append("<button onclick='deleteFile(\"").append(f.getPublicId()).append("\")' class='btn-small delete'>Delete</button></td></tr>");
			}

			String breadcrumb = buildBreadcrumb(currentFolder, user);
			String fullHtml = DASHBOARD_TEMPLATE
					.replace("{{USER_NAME}}", escapeHtml(user.getFullName()))
					.replace("{{PERCENT}}", percentFormatted)
					.replace("{{USED_GB}}", usedGB)
					.replace("{{FREE_GB}}", freeGB)
					.replace("{{BREADCRUMB}}", breadcrumb)
					.replace("{{FOLDER_ROWS}}", folderRows.toString())
					.replace("{{FILE_ROWS}}", fileRows.toString())
					.replace("{{CURRENT_FOLDER}}", currentFolderId != null ? currentFolderId.toString() : "");
			return fullHtml;
		}

		private String buildBreadcrumb(Folder folder, User user) {
			List<Folder> path = new ArrayList<>();
			while (folder != null) { path.add(folder); folder = folder.getParent(); }
			Collections.reverse(path);
			StringBuilder sb = new StringBuilder("<a href='/home'>Root</a>");
			for (Folder f : path) sb.append(" / <a href='/home?folder=").append(f.getId()).append("'>").append(escapeHtml(f.getName())).append("</a>");
			return sb.toString();
		}

		private User getCurrentUser(HttpSession session) {
			Long userId = (Long) session.getAttribute("userId");
			return (userId == null) ? null : userRepo.findById(userId).orElse(null);
		}

		private String escapeHtml(String s) {
			if (s == null) return "";
			return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;");
		}

		private static final String DASHBOARD_TEMPLATE = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="UTF-8"><title>Cloud File Storage</title>
            <style>
                * { margin:0; padding:0; box-sizing:border-box; font-family:'Segoe UI',sans-serif; }
                body { background:linear-gradient(135deg,#667eea 0%,#764ba2 100%); min-height:100vh; padding:20px; }
                .container { max-width:1200px; margin:0 auto; background:white; border-radius:20px; box-shadow:0 20px 60px rgba(0,0,0,0.3); overflow:hidden; }
                .header { background:linear-gradient(135deg,#667eea 0%,#764ba2 100%); color:white; padding:30px 40px; display:flex; justify-content:space-between; align-items:center; }
                .header h1 { font-size:2em; }
                .user-info { display:flex; align-items:center; gap:20px; }
                .user-info span { font-size:1.1em; }
                .logout-btn { background:rgba(255,255,255,0.2); padding:8px 16px; border-radius:8px; color:white; text-decoration:none; }
                .logout-btn:hover { background:rgba(255,255,255,0.3); }
                .content { padding:40px; }
                .storage-card { background:#f8f9fa; border-radius:15px; padding:20px; margin-bottom:30px; box-shadow:0 5px 15px rgba(0,0,0,0.1); }
                .storage-bar { width:100%; height:20px; background:#e9ecef; border-radius:10px; overflow:hidden; margin:10px 0; }
                .storage-fill { height:100%; background:linear-gradient(90deg,#667eea,#764ba2); border-radius:10px; width:0%; transition:width 0.3s; }
                .storage-stats { display:flex; justify-content:space-between; color:#555; font-weight:500; }
                .profile-link { margin-top:10px; text-align:right; }
                .profile-link a { color:#667eea; text-decoration:none; font-weight:600; }
                .upload-card, .folder-card { background:#f8f9fa; border-radius:15px; padding:30px; margin-bottom:40px; box-shadow:0 5px 15px rgba(0,0,0,0.1); }
                .upload-card h2, .folder-card h2 { margin-bottom:20px; color:#333; }
                .upload-form, .folder-form { display:flex; gap:15px; flex-wrap:wrap; align-items:flex-end; }
                .file-input, .folder-input { flex:1; min-width:250px; }
                .file-input label, .folder-input label { display:block; margin-bottom:8px; color:#555; font-weight:500; }
                .file-input input, .folder-input input { width:100%; padding:12px; border:2px solid #ddd; border-radius:8px; font-size:16px; }
                .file-input input:hover, .folder-input input:hover { border-color:#667eea; }
                .btn { background:linear-gradient(135deg,#667eea 0%,#764ba2 100%); color:white; border:none; padding:12px 30px; border-radius:8px; font-size:16px; font-weight:600; cursor:pointer; }
                .btn:hover { transform:translateY(-2px); box-shadow:0 5px 15px rgba(102,126,234,0.4); }
                .btn-small { background:#007bff; color:white; padding:4px 10px; border-radius:5px; text-decoration:none; font-size:12px; border:none; cursor:pointer; margin:0 2px; }
                .btn-small.share { background:#28a745; }
                .btn-small.delete { background:#dc3545; }
                .btn-small.select { background:#6c757d; }
                .table-container { background:white; border-radius:15px; overflow-x:auto; box-shadow:0 5px 15px rgba(0,0,0,0.1); }
                table { width:100%; border-collapse:collapse; }
                th { background:#f8f9fa; color:#333; font-weight:600; padding:15px; text-align:left; border-bottom:2px solid #dee2e6; }
                td { padding:15px; border-bottom:1px solid #dee2e6; }
                tr:hover { background:#f8f9fa; }
                tr.folder-row { background:#f0f7ff; }
                .badge { padding:6px 12px; border-radius:20px; font-size:12px; font-weight:600; color:white; display:inline-block; }
                .badge-uploaded { background-color:#6c757d; }
                .badge-processing { background-color:#ffc107; color:#333; }
                .badge-completed { background-color:#28a745; }
                .footer { text-align:center; padding:20px; color:#666; background:#f8f9fa; }
                .auto-refresh { display:inline-block; margin-left:15px; color:#666; font-size:14px; }
                .share-link-container { margin-top:20px; padding:15px; background:#e8f4fd; border-radius:8px; display:none; }
                .share-link-container input { width:100%; padding:8px; border:1px solid #b8daff; border-radius:5px; }
                .breadcrumb { margin-bottom:20px; font-size:1.1em; }
                .breadcrumb a { color:#667eea; text-decoration:none; }
                .breadcrumb a:hover { text-decoration:underline; }
                .multi-share { margin-bottom:20px; display:flex; gap:10px; }
                .message { background:#d4edda; color:#155724; padding:10px; border-radius:5px; margin-bottom:20px; }
                .error { background:#f8d7da; color:#721c24; padding:10px; border-radius:5px; margin-bottom:20px; }
            </style>
            </head>
            <body>
                <div class="container">
                    <div class="header">
                        <h1>☁️ Cloud File Storage</h1>
                        <div class="user-info">
                            <span>Welcome, {{USER_NAME}}!</span>
                            <a href="/logout" class="logout-btn">Logout</a>
                        </div>
                    </div>
                    <div class="content">
                        <div id="message" style="display:none;"></div>
                        <div id="error" style="display:none;"></div>

                        <div class="storage-card">
                            <h3>Storage Usage (5 GB Free)</h3>
                            <div class="storage-bar">
                                <div class="storage-fill" style="width: {{PERCENT}}%;"></div>
                            </div>
                            <div class="storage-stats">
                                <span>Used: {{USED_GB}} GB</span>
                                <span>Free: {{FREE_GB}} GB</span>
                            </div>
                            <div class="profile-link">
                                <a href="/profile">View Profile →</a>
                            </div>
                        </div>

                        <div class="folder-card">
                            <h2>Create New Folder</h2>
                            <form class="folder-form" action="/create-folder" method="post">
                                <input type="hidden" name="parent" value="{{CURRENT_FOLDER}}">
                                <div class="folder-input">
                                    <label for="folderName">Folder Name</label>
                                    <input type="text" name="name" id="folderName" required>
                                </div>
                                <button type="submit" class="btn">Create Folder</button>
                            </form>
                        </div>

                        <div class="upload-card">
                            <h2>Upload File</h2>
                            <form class="upload-form" action="/upload" method="post" enctype="multipart/form-data">
                                <input type="hidden" name="folder" value="{{CURRENT_FOLDER}}">
                                <div class="file-input">
                                    <label for="file">Choose file</label>
                                    <input type="file" name="file" id="file" required>
                                </div>
                                <button type="submit" class="btn">Upload</button>
                            </form>
                        </div>

                        <div class="multi-share">
                            <button onclick="shareSelected()" class="btn-small share">Share Selected</button>
                            <button onclick="selectAll()" class="btn-small select">Select All</button>
                            <button onclick="deselectAll()" class="btn-small select">Deselect All</button>
                        </div>

                        <div style="display: flex; align-items: center; margin-bottom: 20px;">
                            <button onclick="location.reload()" class="btn" style="background:#6c757d;">🔄 Refresh</button>
                            <div class="auto-refresh">
                                <label><input type="checkbox" id="autoRefresh" checked> Auto-refresh every 5s</label>
                            </div>
                        </div>

                        <div class="breadcrumb">{{BREADCRUMB}}</div>

                        <div class="table-container">
                            <table>
                                <thead><tr><th>Name</th><th>Type</th><th>Size</th><th>Created/Uploaded</th><th>Status</th><th>Action</th></tr></thead>
                                <tbody>{{FOLDER_ROWS}}{{FILE_ROWS}}</tbody>
                            </table>
                        </div>
                        <div id="shareLinkContainer" class="share-link-container">
                            <label>Share link:</label>
                            <input type="text" id="shareLink" readonly onclick="this.select()">
                        </div>
                    </div>
                    <div class="footer"><p>&copy; 2026 Cloud File Storage</p></div>
                </div>
                <script>
                    let refreshInterval;
                    const autoRefresh = document.getElementById('autoRefresh');
                    if(autoRefresh) {
                        autoRefresh.addEventListener('change', function(e) {
                            if(e.target.checked) refreshInterval = setInterval(() => location.reload(), 5000);
                            else clearInterval(refreshInterval);
                        });
                        if(autoRefresh.checked) refreshInterval = setInterval(() => location.reload(), 5000);
                    }

                    async function shareFile(id) {
                        const resp = await fetch('/share/'+id, {method:'POST'});
                        if(resp.ok) {
                            const token = await resp.text();
                            document.getElementById('shareLink').value = window.location.origin + '/shared/' + token;
                            document.getElementById('shareLinkContainer').style.display = 'block';
                        } else alert('Failed');
                    }

                    async function shareSelected() {
                        const ids = Array.from(document.querySelectorAll('.file-checkbox:checked')).map(cb=>cb.value);
                        if(!ids.length) return alert('Select files');
                        const resp = await fetch('/share-multiple', {method:'POST', headers:{'Content-Type':'application/json'}, body:JSON.stringify(ids)});
                        if(resp.ok) {
                            const token = await resp.text();
                            document.getElementById('shareLink').value = window.location.origin + '/shared-zip/' + token;
                            document.getElementById('shareLinkContainer').style.display = 'block';
                        } else alert('Failed');
                    }

                    async function deleteFile(id) {
                        if(confirm('Delete?')) {
                            const resp = await fetch('/delete/'+id, {method:'POST'});
                            if(resp.ok) location.reload(); else alert('Failed');
                        }
                    }

                    async function deleteFolder(id) {
                        if(confirm('Delete folder and all contents?')) {
                            const resp = await fetch('/delete-folder/'+id, {method:'POST'});
                            if(resp.ok) location.reload(); else alert('Failed');
                        }
                    }

                    function selectAll() {
                        document.querySelectorAll('.file-checkbox').forEach(cb => cb.checked = true);
                    }

                    function deselectAll() {
                        document.querySelectorAll('.file-checkbox').forEach(cb => cb.checked = false);
                    }
                </script>
            </body>
            </html>
        """;
	}

	@Controller
	public static class FileController {
		private final UserRepository userRepo;
		private final FileRepository fileRepo;
		private final FolderRepository folderRepo;
		private final FileService fileService;
		private final Map<String, MultiShareToken> multiShareTokens = new HashMap<>();

		record MultiShareToken(Long userId, List<UUID> fileIds, LocalDateTime createdAt) {}

		public FileController(UserRepository userRepo, FileRepository fileRepo,
							  FolderRepository folderRepo, FileService fileService) {
			this.userRepo = userRepo;
			this.fileRepo = fileRepo;
			this.folderRepo = folderRepo;
			this.fileService = fileService;
		}

		private User getCurrentUser(HttpSession session) {
			Long uid = (Long) session.getAttribute("userId");
			return uid == null ? null : userRepo.findById(uid).orElse(null);
		}

		@PostMapping("/create-folder")
		public String createFolder(@RequestParam String name, @RequestParam(required=false) Long parent,
								   HttpSession session, RedirectAttributes ra) {
			User user = getCurrentUser(session);
			if (user == null) return "redirect:/login";
			try {
				fileService.createFolder(name, user, parent);
				ra.addFlashAttribute("message", "Folder created");
			} catch (Exception e) { ra.addFlashAttribute("error", e.getMessage()); }
			return "redirect:/home" + (parent!=null && parent>0 ? "?folder="+parent : "");
		}

		@PostMapping("/delete-folder/{folderId}")
		@ResponseBody
		public ResponseEntity<String> deleteFolder(@PathVariable Long folderId, HttpSession session) {
			User user = getCurrentUser(session);
			if (user == null) return ResponseEntity.status(401).body("Unauthorized");
			try {
				Folder f = folderRepo.findByUserAndId(user, folderId).orElseThrow();
				fileService.deleteFolder(f, user);
				return ResponseEntity.ok("Deleted");
			} catch (Exception e) { return ResponseEntity.badRequest().body(e.getMessage()); }
		}

		@PostMapping("/upload")
		public String upload(@RequestParam MultipartFile file, @RequestParam(required=false) Long folder,
							 HttpSession session, RedirectAttributes ra) {
			User user = getCurrentUser(session);
			if (user == null) return "redirect:/login";
			try {
				fileService.uploadFile(file, user, folder);
				ra.addFlashAttribute("message", "Uploaded " + file.getOriginalFilename());
			} catch (Exception e) { ra.addFlashAttribute("error", e.getMessage()); }
			return "redirect:/home" + (folder!=null && folder>0 ? "?folder="+folder : "");
		}

		@GetMapping("/download/{publicId}")
		public ResponseEntity<org.springframework.core.io.Resource> download(@PathVariable UUID publicId, HttpSession session) {
			User user = getCurrentUser(session);
			if (user == null) return ResponseEntity.status(401).build();
			try {
				FileEntity f = fileRepo.findByPublicId(publicId).orElseThrow();
				if (!f.getUser().getId().equals(user.getId())) return ResponseEntity.status(403).build();
				Path path = fileService.getFilePath(f.getStoredFilename());
				if (!Files.exists(path)) return ResponseEntity.notFound().build();
				org.springframework.core.io.FileSystemResource resource = new org.springframework.core.io.FileSystemResource(path.toFile());
				return ResponseEntity.ok()
						.header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + f.getOriginalFilename() + "\"")
						.contentType(MediaType.APPLICATION_OCTET_STREAM)
						.body(resource);
			} catch (Exception e) { return ResponseEntity.status(500).build(); }
		}

		@PostMapping("/share/{publicId}")
		@ResponseBody
		public ResponseEntity<String> share(@PathVariable UUID publicId, HttpSession session) {
			User user = getCurrentUser(session);
			if (user == null) return ResponseEntity.status(401).body("Unauthorized");
			try {
				String token = fileService.generateShareToken(publicId, user);
				return ResponseEntity.ok(token);
			} catch (Exception e) { return ResponseEntity.badRequest().body(e.getMessage()); }
		}

		@PostMapping("/share-multiple")
		@ResponseBody
		public ResponseEntity<String> shareMultiple(@RequestBody List<UUID> publicIds, HttpSession session) {
			User user = getCurrentUser(session);
			if (user == null) return ResponseEntity.status(401).body("Unauthorized");
			if (publicIds.isEmpty()) return ResponseEntity.badRequest().body("No files");
			String token = UUID.randomUUID().toString();
			multiShareTokens.put(token, new MultiShareToken(user.getId(), publicIds, LocalDateTime.now()));
			multiShareTokens.entrySet().removeIf(e -> e.getValue().createdAt().isBefore(LocalDateTime.now().minusHours(1)));
			return ResponseEntity.ok(token);
		}

		@GetMapping("/shared/{token}")
		public ResponseEntity<org.springframework.core.io.Resource> sharedDownload(@PathVariable String token) {
			try {
				FileEntity f = fileRepo.findByShareToken(token).orElseThrow();
				Path path = fileService.getFilePath(f.getStoredFilename());
				if (!Files.exists(path)) return ResponseEntity.notFound().build();
				String contentType = Files.probeContentType(path);
				if (contentType == null) contentType = MediaType.APPLICATION_OCTET_STREAM_VALUE;
				org.springframework.core.io.FileSystemResource resource = new org.springframework.core.io.FileSystemResource(path.toFile());
				return ResponseEntity.ok()
						.header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + f.getOriginalFilename() + "\"")
						.contentType(MediaType.parseMediaType(contentType))
						.body(resource);
			} catch (Exception e) { return ResponseEntity.notFound().build(); }
		}

		@GetMapping("/shared-zip/{token}")
		public ResponseEntity<org.springframework.core.io.Resource> sharedZip(@PathVariable String token) {
			MultiShareToken t = multiShareTokens.get(token);
			if (t == null) return ResponseEntity.notFound().build();
			try {
				User user = userRepo.findById(t.userId()).orElseThrow();
				List<FileEntity> files = fileRepo.findByUserAndPublicIdIn(user, t.fileIds());
				if (files.isEmpty()) return ResponseEntity.notFound().build();
				File zip = fileService.createZipFromFiles(files, "shared.zip");
				org.springframework.core.io.FileSystemResource resource = new org.springframework.core.io.FileSystemResource(zip);
				zip.deleteOnExit();
				return ResponseEntity.ok()
						.header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"shared.zip\"")
						.contentType(MediaType.APPLICATION_OCTET_STREAM)
						.body(resource);
			} catch (Exception e) { return ResponseEntity.status(500).build(); }
		}

		@PostMapping("/delete/{publicId}")
		@ResponseBody
		public ResponseEntity<String> delete(@PathVariable UUID publicId, HttpSession session) {
			User user = getCurrentUser(session);
			if (user == null) return ResponseEntity.status(401).body("Unauthorized");
			try {
				fileService.deleteFile(publicId, user);
				return ResponseEntity.ok("Deleted");
			} catch (Exception e) { return ResponseEntity.badRequest().body(e.getMessage()); }
		}
	}

	@Controller
	public static class ChunkUploadController {
		private final UserRepository userRepo;
		private final FileService fileService;
		private final FileChunkRepository chunkRepo;
		private final ProcessedUploadRepository processedRepo;

		public ChunkUploadController(UserRepository userRepo,
									 FileService fileService,
									 FileChunkRepository chunkRepo,
									 ProcessedUploadRepository processedRepo) {
			this.userRepo = userRepo;
			this.fileService = fileService;
			this.chunkRepo = chunkRepo;
			this.processedRepo = processedRepo;
		}

		private User getCurrentUser(HttpSession session) {
			Long uid = (Long) session.getAttribute("userId");
			return uid == null ? null : userRepo.findById(uid).orElse(null);
		}

		@PostMapping("/upload/chunk")
		public ResponseEntity<String> uploadChunk(
				@RequestParam("fileId") UUID fileId,
				@RequestParam("chunk") int chunkNumber,
				@RequestParam("total") int totalChunks,
				@RequestParam("uploadId") String uploadId,
				@RequestParam("filename") String originalName,
				@RequestParam("file") MultipartFile chunk,
				HttpSession session) {

			User user = getCurrentUser(session);
			if (user == null) return ResponseEntity.status(401).body("Unauthorized");

			try {
				if (processedRepo.existsById(uploadId)) {
					return ResponseEntity.status(HttpStatus.CONFLICT).body("Upload already completed");
				}

				Path chunkDir = fileService.getStoragePath().resolve("chunks").resolve(uploadId);
				Files.createDirectories(chunkDir);
				String chunkName = "chunk_" + chunkNumber;
				Path target = chunkDir.resolve(chunkName);
				chunk.transferTo(target.toFile());

				FileChunk fileChunk = new FileChunk();
				fileChunk.setFileId(fileId);
				fileChunk.setChunkNumber(chunkNumber);
				fileChunk.setTotalChunks(totalChunks);
				fileChunk.setStoredChunkName(chunkName);
				fileChunk.setSize(chunk.getSize());
				fileChunk.setUploadedAt(LocalDateTime.now());
				fileChunk.setUploadId(uploadId);
				chunkRepo.save(fileChunk);

				if (chunkNumber == totalChunks - 1) {
					fileService.mergeChunksAsync(fileId, uploadId, totalChunks, user, originalName);
				}

				return ResponseEntity.ok("Chunk " + chunkNumber + " uploaded");
			} catch (Exception e) {
				return ResponseEntity.badRequest().body(e.getMessage());
			}
		}
	}

	@Controller
	public static class ProfileController {
		private final UserRepository userRepo;
		private final FileService fileService;
		private final long MAX_STORAGE = 5L * 1024 * 1024 * 1024;

		public ProfileController(UserRepository userRepo, FileService fileService) {
			this.userRepo = userRepo;
			this.fileService = fileService;
		}

		@GetMapping("/profile")
		@ResponseBody
		public String profile(HttpSession session) {
			User user = getCurrentUser(session);
			if (user == null) return "redirect:/login";
			long used = user.getTotalStorageUsed();
			double percent = (used * 100.0) / MAX_STORAGE;
			String percentFormatted = String.format("%.1f", percent);
			String usedGB = String.format("%.2f", used / (1024.0 * 1024 * 1024));
			String freeGB = String.format("%.2f", (MAX_STORAGE - used) / (1024.0 * 1024 * 1024));
			String picUrl = user.getProfilePicturePath() != null ? "/profile-pic/" + user.getId() : "https://via.placeholder.com/150";
			return PROFILE_TEMPLATE
					.replace("{{USERNAME}}", escapeHtml(user.getUsername()))
					.replace("{{FULL_NAME}}", escapeHtml(user.getFullName()))
					.replace("{{EMAIL}}", escapeHtml(user.getEmail()))
					.replace("{{PHONE}}", escapeHtml(user.getPhone()))
					.replace("{{PERCENT}}", percentFormatted)
					.replace("{{USED_GB}}", usedGB)
					.replace("{{FREE_GB}}", freeGB)
					.replace("{{PROFILE_PIC_URL}}", picUrl);
		}

		@GetMapping("/profile-pic/{userId}")
		public ResponseEntity<org.springframework.core.io.Resource> getProfilePic(@PathVariable Long userId) {
			try {
				User u = userRepo.findById(userId).orElse(null);
				if (u == null || u.getProfilePicturePath() == null) return ResponseEntity.notFound().build();
				Path path = Paths.get(System.getProperty("user.home"), "cloudstorage", "uploads").resolve(u.getProfilePicturePath());
				if (!Files.exists(path)) return ResponseEntity.notFound().build();
				String contentType = Files.probeContentType(path);
				if (contentType == null) contentType = MediaType.APPLICATION_OCTET_STREAM_VALUE;
				org.springframework.core.io.FileSystemResource resource = new org.springframework.core.io.FileSystemResource(path.toFile());
				return ResponseEntity.ok().contentType(MediaType.parseMediaType(contentType)).body(resource);
			} catch (Exception e) { return ResponseEntity.notFound().build(); }
		}

		@GetMapping("/profile/edit")
		@ResponseBody
		public String editForm(HttpSession session) {
			User u = getCurrentUser(session);
			if (u == null) return "redirect:/login";
			return EDIT_PROFILE_TEMPLATE
					.replace("{{FULL_NAME}}", escapeHtml(u.getFullName()))
					.replace("{{EMAIL}}", escapeHtml(u.getEmail()))
					.replace("{{PHONE}}", escapeHtml(u.getPhone()));
		}

		@PostMapping("/profile/update")
		public String updateProfile(@RequestParam String fullName, @RequestParam String email,
									@RequestParam String phone, HttpSession session, RedirectAttributes ra) {
			User u = getCurrentUser(session);
			if (u == null) return "redirect:/login";
			if (!u.getEmail().equals(email) && userRepo.findByEmail(email).isPresent()) {
				ra.addFlashAttribute("error", "Email already in use");
				return "redirect:/profile/edit";
			}
			u.setFullName(fullName); u.setEmail(email); u.setPhone(phone);
			userRepo.save(u);
			ra.addFlashAttribute("message", "Profile updated");
			return "redirect:/profile";
		}

		@PostMapping("/profile/picture")
		public String uploadPic(@RequestParam MultipartFile file, HttpSession session, RedirectAttributes ra) {
			User u = getCurrentUser(session);
			if (u == null) return "redirect:/login";
			try {
				if (file.isEmpty() || file.getContentType() == null || !file.getContentType().startsWith("image/"))
					throw new RuntimeException("Please select an image file");
				fileService.saveProfilePicture(file, u);
				ra.addFlashAttribute("message", "Profile picture updated");
			} catch (Exception e) { ra.addFlashAttribute("error", e.getMessage()); }
			return "redirect:/profile";
		}

		private User getCurrentUser(HttpSession s) {
			Long id = (Long) s.getAttribute("userId");
			return id == null ? null : userRepo.findById(id).orElse(null);
		}

		private String escapeHtml(String s) {
			if (s == null) return "";
			return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;");
		}

		private static final String PROFILE_TEMPLATE = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="UTF-8"><title>Profile</title>
            <style>
                * { margin:0; padding:0; box-sizing:border-box; font-family:'Segoe UI',sans-serif; }
                body { background:linear-gradient(135deg,#667eea 0%,#764ba2 100%); min-height:100vh; padding:20px; }
                .container { max-width:800px; margin:0 auto; background:white; border-radius:20px; box-shadow:0 20px 60px rgba(0,0,0,0.3); overflow:hidden; }
                .header { background:linear-gradient(135deg,#667eea 0%,#764ba2 100%); color:white; padding:30px 40px; display:flex; justify-content:space-between; align-items:center; }
                .header h1 { font-size:2em; }
                .back-btn { background:rgba(255,255,255,0.2); padding:8px 16px; border-radius:8px; color:white; text-decoration:none; }
                .back-btn:hover { background:rgba(255,255,255,0.3); }
                .content { padding:40px; }
                .profile-card { background:#f8f9fa; border-radius:15px; padding:30px; margin-bottom:30px; box-shadow:0 5px 15px rgba(0,0,0,0.1); }
                .profile-header { display:flex; align-items:center; gap:20px; margin-bottom:20px; }
                .profile-pic { width:100px; height:100px; border-radius:50%; object-fit:cover; }
                .profile-field { margin-bottom:15px; }
                .profile-field label { font-weight:600; color:#555; display:inline-block; width:120px; }
                .profile-field span { color:#333; }
                .btn-small { background:#007bff; color:white; padding:8px 16px; border-radius:5px; text-decoration:none; display:inline-block; margin-top:10px; }
                .btn-small:hover { background:#0056b3; }
                .upload-card { background:#f8f9fa; border-radius:15px; padding:30px; margin-bottom:40px; box-shadow:0 5px 15px rgba(0,0,0,0.1); }
                .file-input { margin-bottom:15px; }
                .file-input input { width:100%; padding:10px; border:2px solid #ddd; border-radius:8px; }
                .btn { background:linear-gradient(135deg,#667eea 0%,#764ba2 100%); color:white; border:none; padding:12px 30px; border-radius:8px; font-size:16px; font-weight:600; cursor:pointer; }
                .btn:hover { transform:translateY(-2px); box-shadow:0 5px 15px rgba(102,126,234,0.4); }
                .storage-section { margin-top:30px; }
                .storage-bar { width:100%; height:20px; background:#e9ecef; border-radius:10px; overflow:hidden; margin:10px 0; }
                .storage-fill { height:100%; background:linear-gradient(90deg,#667eea,#764ba2); border-radius:10px; width:0%; }
                .storage-stats { display:flex; justify-content:space-between; color:#555; font-weight:500; }
                .footer { text-align:center; padding:20px; color:#666; background:#f8f9fa; }
                .message { background:#d4edda; color:#155724; padding:10px; border-radius:5px; margin-bottom:20px; }
                .error { background:#f8d7da; color:#721c24; padding:10px; border-radius:5px; margin-bottom:20px; }
            </style>
            </head>
            <body>
                <div class="container">
                    <div class="header">
                        <h1>User Profile</h1>
                        <a href="/home" class="back-btn">← Back to Files</a>
                    </div>
                    <div class="content">
                        <div id="message" style="display:none;"></div>
                        <div id="error" style="display:none;"></div>
                        
                        <div class="profile-card">
                            <div class="profile-header">
                                <img src="{{PROFILE_PIC_URL}}" alt="Profile Picture" class="profile-pic">
                                <div>
                                    <h2>{{FULL_NAME}}</h2>
                                    <p>{{EMAIL}}</p>
                                </div>
                            </div>
                            <hr>
                            <div class="profile-field"><label>Username:</label> <span>{{USERNAME}}</span></div>
                            <div class="profile-field"><label>Full Name:</label> <span>{{FULL_NAME}}</span></div>
                            <div class="profile-field"><label>Email:</label> <span>{{EMAIL}}</span></div>
                            <div class="profile-field"><label>Phone:</label> <span>{{PHONE}}</span></div>
                            <a href="/profile/edit" class="btn-small">Edit Profile</a>
                        </div>

                        <div class="upload-card">
                            <h3>Update Profile Picture</h3>
                            <form method="post" action="/profile/picture" enctype="multipart/form-data">
                                <div class="file-input">
                                    <input type="file" name="file" accept="image/*" required>
                                </div>
                                <button type="submit" class="btn">Upload Picture</button>
                            </form>
                        </div>

                        <div class="storage-section">
                            <h3>Storage Usage (5 GB Free)</h3>
                            <div class="storage-bar">
                                <div class="storage-fill" style="width: {{PERCENT}}%;"></div>
                            </div>
                            <div class="storage-stats">
                                <span>Used: {{USED_GB}} GB ({{PERCENT}}%)</span>
                                <span>Free: {{FREE_GB}} GB</span>
                            </div>
                        </div>
                    </div>
                    <div class="footer">
                        <p>&copy; 2026 Cloud File Storage. All rights reserved.</p>
                    </div>
                </div>
                <script>
                    const urlParams = new URLSearchParams(window.location.search);
                    const sessionMessage = sessionStorage.getItem('message');
                    const sessionError = sessionStorage.getItem('error');
                    
                    if(sessionMessage) {
                        document.getElementById('message').style.display = 'block';
                        document.getElementById('message').innerText = sessionMessage;
                        sessionStorage.removeItem('message');
                    }
                    if(sessionError) {
                        document.getElementById('error').style.display = 'block';
                        document.getElementById('error').innerText = sessionError;
                        sessionStorage.removeItem('error');
                    }
                </script>
            </body>
            </html>
        """;

		private static final String EDIT_PROFILE_TEMPLATE = """
            <!DOCTYPE html>
            <html>
            <head><meta charset="UTF-8"><title>Edit Profile</title>
            <style>
                * { margin:0; padding:0; box-sizing:border-box; font-family:'Segoe UI',sans-serif; }
                body { background:linear-gradient(135deg,#667eea 0%,#764ba2 100%); min-height:100vh; display:flex; align-items:center; justify-content:center; padding:20px; }
                .container { max-width:500px; width:100%; background:white; border-radius:20px; box-shadow:0 20px 60px rgba(0,0,0,0.3); overflow:hidden; padding:40px; }
                h1 { color:#667eea; margin-bottom:30px; text-align:center; }
                .form-group { margin-bottom:15px; }
                label { display:block; margin-bottom:5px; color:#555; }
                input { width:100%; padding:10px; border:2px solid #ddd; border-radius:8px; }
                .btn { background:linear-gradient(135deg,#667eea 0%,#764ba2 100%); color:white; border:none; padding:12px 30px; border-radius:8px; font-size:16px; font-weight:600; cursor:pointer; text-decoration:none; display:inline-block; margin-top:10px; }
                .btn-secondary { background:#6c757d; }
                .btn-secondary:hover { background:#5a6268; }
                .button-group { display:flex; gap:10px; margin-top:20px; }
            </style>
            </head>
            <body>
                <div class="container">
                    <h1>Edit Profile</h1>
                    <form action="/profile/update" method="post">
                        <div class="form-group">
                            <label>Full Name</label>
                            <input type="text" name="fullName" value="{{FULL_NAME}}" required>
                        </div>
                        <div class="form-group">
                            <label>Email</label>
                            <input type="email" name="email" value="{{EMAIL}}" required>
                        </div>
                        <div class="form-group">
                            <label>Phone</label>
                            <input type="tel" name="phone" value="{{PHONE}}" required>
                        </div>
                        <div class="button-group">
                            <button type="submit" class="btn">Save Changes</button>
                            <a href="/profile" class="btn btn-secondary">Cancel</a>
                        </div>
                    </form>
                </div>
            </body>
            </html>
        """;
	}
}
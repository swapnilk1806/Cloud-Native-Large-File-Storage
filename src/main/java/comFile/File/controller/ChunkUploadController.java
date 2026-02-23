package comFile.File.controller;

import comFile.File.entity.User;
import comFile.File.repository.UserRepository;
import comFile.File.repository.FileChunkRepository;
import comFile.File.repository.ProcessedUploadRepository;
import comFile.File.service.FileService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import jakarta.servlet.http.HttpSession;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.UUID;

@Controller
public class ChunkUploadController {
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

            comFile.File.entity.FileChunk fileChunk = new comFile.File.entity.FileChunk();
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

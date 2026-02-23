package comFile.File.controller;

import comFile.File.entity.*;
import comFile.File.repository.*;
import comFile.File.service.FileService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import jakarta.servlet.http.HttpSession;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.*;

@Controller
public class FileController {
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

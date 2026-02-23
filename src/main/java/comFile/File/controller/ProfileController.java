package comFile.File.controller;

import comFile.File.entity.User;
import comFile.File.repository.UserRepository;
import comFile.File.service.FileService;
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

@Controller
public class ProfileController {
    private final UserRepository userRepo;
    private final FileService fileService;
    private final long MAX_STORAGE = 5L * 1024 * 1024 * 1024;

    public ProfileController(UserRepository userRepo, FileService fileService) {
        this.userRepo = userRepo;
        this.fileService = fileService;
    }

    @GetMapping("/profile")
    public String profile(HttpSession session, org.springframework.ui.Model model) {
        User user = getCurrentUser(session);
        if (user == null) return "redirect:/login";
        
        long used = user.getTotalStorageUsed();
        double percent = (used * 100.0) / MAX_STORAGE;
        String percentFormatted = String.format("%.1f", percent);
        String usedGB = String.format("%.2f", used / (1024.0 * 1024 * 1024));
        String freeGB = String.format("%.2f", (MAX_STORAGE - used) / (1024.0 * 1024 * 1024));
        String picUrl = user.getProfilePicturePath() != null ? "/profile-pic/" + user.getId() : "https://via.placeholder.com/150";
        
        // Add attributes to model
        model.addAttribute("USERNAME", user.getUsername());
        model.addAttribute("FULL_NAME", user.getFullName());
        model.addAttribute("EMAIL", user.getEmail());
        model.addAttribute("PHONE", user.getPhone());
        model.addAttribute("PERCENT", percentFormatted);
        model.addAttribute("USED_GB", usedGB);
        model.addAttribute("FREE_GB", freeGB);
        model.addAttribute("PROFILE_PIC_URL", picUrl);
        
        return "profile";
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
    public String editForm(HttpSession session, org.springframework.ui.Model model) {
        User u = getCurrentUser(session);
        if (u == null) return "redirect:/login";
        
        model.addAttribute("FULL_NAME", u.getFullName());
        model.addAttribute("EMAIL", u.getEmail());
        model.addAttribute("PHONE", u.getPhone());
        
        return "edit-profile";
    }

    @PostMapping("/profile/update")
    public String updateProfile(@RequestParam String fullName, @RequestParam String email,
                                @RequestParam String phone, HttpSession session, RedirectAttributes ra) {
        User u = getCurrentUser(session);
        if (u == null) return "redirect:/login";
        if (!u.getEmail().equals(email) && userRepo.existsByEmail(email)) {
            ra.addFlashAttribute("error", "Email already in use");
            return "redirect:/profile/edit";
        }
        u.setFullName(fullName); 
        u.setEmail(email); 
        u.setPhone(phone);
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
}

package comFile.File.controller;

import comFile.File.entity.*;
import comFile.File.repository.UserRepository;
import comFile.File.repository.FolderRepository;
import comFile.File.service.FileService;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;

import jakarta.servlet.http.HttpSession;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Controller
public class HomeController {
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
    public String home(@RequestParam(required = false) Long folder, HttpSession session, org.springframework.ui.Model model) {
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
        
        // Add attributes to model
        model.addAttribute("USER_NAME", user.getFullName());
        model.addAttribute("PERCENT", percentFormatted);
        model.addAttribute("USED_GB", usedGB);
        model.addAttribute("FREE_GB", freeGB);
        model.addAttribute("BREADCRUMB", breadcrumb);
        model.addAttribute("FOLDER_ROWS", folderRows.toString());
        model.addAttribute("FILE_ROWS", fileRows.toString());
        model.addAttribute("CURRENT_FOLDER", currentFolderId != null ? currentFolderId.toString() : "");
        
        return "dashboard";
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
}

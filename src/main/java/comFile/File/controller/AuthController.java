package comFile.File.controller;

import comFile.File.entity.User;
import comFile.File.repository.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class AuthController {
    private final UserRepository userRepo;
    private final PasswordEncoder passwordEncoder;

    public AuthController(UserRepository userRepo, PasswordEncoder passwordEncoder) {
        this.userRepo = userRepo;
        this.passwordEncoder = passwordEncoder;
    }

    @GetMapping("/login")
    public String loginPage() { 
        return "login"; 
    }

    @GetMapping("/register")
    public String registerPage() { 
        return "register"; 
    }

    @PostMapping("/register")
    public String register(@RequestParam String username, 
                           @RequestParam String fullName,
                           @RequestParam String email, 
                           @RequestParam String phone,
                           @RequestParam String password, 
                           RedirectAttributes ra) {
        if (userRepo.existsByUsername(username)) {
            ra.addFlashAttribute("error", "Username taken");
            return "redirect:/register";
        }
        if (userRepo.existsByEmail(email)) {
            ra.addFlashAttribute("error", "Email already used");
            return "redirect:/register";
        }
        User user = new User(username, fullName, email, phone, passwordEncoder.encode(password));
        userRepo.save(user);
        ra.addFlashAttribute("message", "Registration successful! Please login.");
        return "redirect:/login";
    }
}

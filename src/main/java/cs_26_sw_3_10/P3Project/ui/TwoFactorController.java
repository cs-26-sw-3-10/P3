package cs_26_sw_3_10.P3Project.ui;

import jakarta.servlet.http.HttpSession;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import cs_26_sw_3_10.P3Project.platform.security.CookieCreater;
import cs_26_sw_3_10.P3Project.platform.security.LoginAttemptService;
import cs_26_sw_3_10.P3Project.platform.security.TotpService;
import cs_26_sw_3_10.P3Project.platform.security.UserService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.security.Principal;

/**
 * 2FA-siderne. Forkerte koder tælles pr. bruger i LoginAttemptService: efter 5 forkerte
 * logges brugeren ud, og 2FA er spærret i 15 minutter, også hvis man logger ind igen.
 */
@Controller
@RequestMapping("/2fa")
public class TwoFactorController {

    private static final String APP_NAME = "Tina_KST Journal Website";

    private final TotpService totpService;
    private final UserService userService;
    private final LoginAttemptService loginAttempts;
    private final CookieCreater cookieCreater;

    public TwoFactorController(TotpService totpService, UserService userService,
                               LoginAttemptService loginAttempts,  CookieCreater cookieCreater) {
        this.totpService = totpService;
        this.userService = userService;
        this.loginAttempts = loginAttempts;
        this.cookieCreater = cookieCreater;
    }

    // Logger brugeren ud og sender til login-siden med beskeden om for mange forsøg
    private static String lockOut(HttpSession session) {
        session.invalidate();
        SecurityContextHolder.clearContext();
        return "redirect:/login?locked";
    }

    @GetMapping("/setup")
    public String setup(HttpSession session, Model model, Principal principal) throws Exception {
        if (userService.hasTotp(principal.getName())) return "redirect:/2fa/verify";
        if (loginAttempts.twoFactorBlocked(principal.getName())) return lockOut(session);

        //genererer kun et secret hvis den ikke eksistere
        String secret = (String) session.getAttribute("pending2faSecret");
        if (secret == null) 
        {   
        secret = totpService.generateSecret();
        session.setAttribute("pending2faSecret", secret);
        }
        session.setAttribute("pending2faSecret", secret);
        model.addAttribute("qrHtml", totpService.getQrCodeHtml(APP_NAME, principal.getName(), secret));
        model.addAttribute("secret", secret);
        return "authenticationsetup";
    }

    @PostMapping("/setup")
    public String confirmSetup(@RequestParam String pin, HttpSession session,
                               Model model, Principal principal,  HttpServletRequest req, HttpServletResponse res) throws Exception {
        String secret = (String) session.getAttribute("pending2faSecret");
        if (secret == null) return "redirect:/2fa/setup";
        if (loginAttempts.twoFactorBlocked(principal.getName())) return lockOut(session);

        if (totpService.validatePin(pin, secret)) {
            userService.saveTotpSecret(principal.getName(), secret);
            loginAttempts.twoFactorSucceeded(principal.getName());
            session.removeAttribute("pending2faSecret");
            session.setAttribute("2faVerified", true);
            cookieCreater.remember(principal.getName(), req, res);   // sets cookie + DB row
            return "redirect:/kalender";
        }
        if (loginAttempts.twoFactorFailed(principal.getName())) return lockOut(session);
        model.addAttribute("error", "Invalid code - please try again.");
        model.addAttribute("secret", secret);
        model.addAttribute("qrHtml", totpService.getQrCodeHtml(APP_NAME, principal.getName(), secret));
        return "authenticationsetup";
    }

    @GetMapping("/verify")
    public String verifyForm(HttpSession session, Principal principal) {
        if (!userService.hasTotp(principal.getName())) return "redirect:/2fa/setup";
        if (loginAttempts.twoFactorBlocked(principal.getName())) return lockOut(session);
        return "authenticationverification";
    }
    

    @PostMapping("/verify")
    public String verify(@RequestParam String pin, HttpSession session,
                         Model model, Principal principal,  HttpServletRequest req, HttpServletResponse res) throws Exception {
        String secret = userService.getTotpSecret(principal.getName());
        if (secret == null) return "redirect:/2fa/setup";
        // Spærret: koden tjekkes slet ikke, så den ikke kan gættes videre
        if (loginAttempts.twoFactorBlocked(principal.getName())) return lockOut(session);

        if (totpService.validatePin(pin, secret)) {
            loginAttempts.twoFactorSucceeded(principal.getName());
            session.setAttribute("2faVerified", true);
            cookieCreater.remember(principal.getName(), req, res);   // sets cookie + DB row
            return "redirect:/kalender";
        }

        if (loginAttempts.twoFactorFailed(principal.getName())) return lockOut(session);
        model.addAttribute("error", "Invalid code - please try again.");
        return "authenticationverification";
    }
}
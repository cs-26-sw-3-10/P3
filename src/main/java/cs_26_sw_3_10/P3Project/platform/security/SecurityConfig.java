package cs_26_sw_3_10.P3Project.platform.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.csrf.CsrfException;
import java.util.Map;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
/**
 * Sikkerhedsopsætning for systemet: hvem der må se hvad, hvordan man logger ind,
 * og hvad der sker, når man logger ud.
 *
 * Spring Security tilføjer selv CSRF-beskyttelse, sessionshåndtering og
 * sikkerheds-headers, så dem skal vi ikke sætte op her.
 */
@Configuration
public class SecurityConfig {

    /**
     * Kæden af sikkerhedstjek, som alle forespørgsler går igennem,
     * før de når frem til vores controllers.
     */
    @Bean
    SecurityFilterChain filterChain(HttpSecurity http, UserService userService,
                                    LoginAttemptService loginAttempts,  CookieCreater cookie) throws Exception {
        http
            // Spærret brugernavn eller IP-adresse: stop login, før kodeordet tjekkes
            .addFilterBefore(new LoginAttemptFilter(loginAttempts), UsernamePasswordAuthenticationFilter.class)
            // Hvem må se hvad. Reglerne tjekkes oppefra, og den første, der passer, gælder.
            .authorizeHttpRequests(auth -> auth
                // Login-siden og CSS/JS er åbne for alle, så login-siden kan vises korrekt
                .requestMatchers("/login", "/error", "/css/**", "/js/**").permitAll()
                 // password logged in brugere kan tilgå 2FA siderne
                .requestMatchers("/2fa/**").authenticated() 
                 // Alt andet kræver login OG færdig 2FA, også nye sider, vi tilføjer senere
                .anyRequest().access((authSupplier, request) -> {
                    Authentication a = authSupplier.get();
                    boolean loggedIn = a != null && a.isAuthenticated()
                            && !(a instanceof AnonymousAuthenticationToken);
                    HttpSession session = request.getRequest().getSession(false);
                    boolean verified = session != null
                            && Boolean.TRUE.equals(session.getAttribute("2faVerified"));
                    return new AuthorizationDecision(loggedIn && verified);
                 }))
                    
            // Login med vores egen formular i login.html
            .formLogin(form -> form
                // Vores egen login-side. Spring tjekker selv brugernavn og kodeord ved POST /login
                .loginPage("/login")
                   // Efter login sendes brugeren til 2FA verify (hvis de har en hemmelighed) eller 2FA setup
                .successHandler((req, res, auth) -> {
                    loginAttempts.loginSucceeded(auth.getName());
                    
                    
                  // Har cookie, skip 2fa og send til kalender
                 if (userService.hasTotp(auth.getName())
                     && cookie.isRemembered(auth.getName(), req)) {
                         req.getSession().setAttribute("2faVerified", true);
                         res.sendRedirect("/kalender");
                         return;
                    }
                    
                    req.getSession().setAttribute("2faVerified", false);
                    res.sendRedirect(userService.hasTotp(auth.getName())
                            ? "/2fa/verify" : "/2fa/setup");
                })
                // Forkert brugernavn eller kodeord: tæl forsøget (se LoginAttemptService)
                .failureHandler((req, res, ex) -> {
                    String username = req.getParameter("username");
                    loginAttempts.loginFailed(username, req.getRemoteAddr());
                    res.sendRedirect(loginAttempts.loginBlocked(username, req.getRemoteAddr())
                            ? "/login?locked" : "/login?error");
                })
                .permitAll())
            .exceptionHandling(e -> e.accessDeniedHandler((req, res, ex) -> {
                // Manglende eller forkert CSRF-token: svar 403. Det sker typisk, når siden
                // har stået åben, til sessionen udløb. Kalenderens fetch-kald beder om JSON
                // og får en dansk fejltekst, som vises til brugeren.
                if (ex instanceof CsrfException) {
                    res.setStatus(HttpServletResponse.SC_FORBIDDEN);
                    String accept = req.getHeader("Accept");
                    if (accept != null && accept.contains("application/json")) {
                        res.setContentType("application/json;charset=UTF-8");
                        res.getWriter().write("{\"error\":\"Siden er udløbet. Genindlæs siden og prøv igen.\"}");
                    } else {
                        res.sendError(HttpServletResponse.SC_FORBIDDEN);
                    }
                    return;
                }
                // Logget ind men 2FA ikke færdig: send til den rigtige 2FA side
                Authentication auth = SecurityContextHolder.getContext().getAuthentication();
                res.sendRedirect(auth != null && userService.hasTotp(auth.getName())
                        ? "/2fa/verify" : "/2fa/setup");
            }))
            // Ved logud (POST /logout) afsluttes sessionen, og brugeren sendes til login-siden
            .logout(logout -> logout.logoutSuccessUrl("/login?logout"));

        return http.build();
    }

    /**
     * Sådan gemmes og tjekkes kodeord. Spring Security bruger den sammen med
     * UserService (brugerne i "Users"-tabellen) ved login.
     *
     * Kun bcrypt er tilladt. Kodeord gemmes som {bcrypt}..., og kodeord i alle andre
     * formater, fx {noop} (almindelig tekst) eller SHA-256 uden salt, afvises altid.
     * Statisk, så den kan oprettes før resten af klassen.
     */
    @Bean
    static PasswordEncoder passwordEncoder() {
        DelegatingPasswordEncoder encoder =
            new DelegatingPasswordEncoder("bcrypt", Map.of("bcrypt", new BCryptPasswordEncoder()));
        encoder.setDefaultPasswordEncoderForMatches(new PasswordEncoder() {
            @Override
            public String encode(CharSequence rawPassword) {
                throw new UnsupportedOperationException("Kodeord gemmes kun som bcrypt");
            }

            @Override
            public boolean matches(CharSequence rawPassword, String encodedPassword) {
                return false;
            }
        });
        return encoder;
    }
}

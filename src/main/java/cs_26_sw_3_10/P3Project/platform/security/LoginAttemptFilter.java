package cs_26_sw_3_10.P3Project.platform.security;

import java.io.IOException;

import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Stopper et login (POST /login), hvis brugernavnet eller IP-adressen er spærret efter for
 * mange forkerte forsøg. Kodeordet bliver slet ikke tjekket, så et spærret brugernavn kan ikke
 * bruges til at gætte videre, heller ikke med det rigtige kodeord.
 *
 * Sættes ind i SecurityConfig lige før Springs eget login-filter. Den er ikke en @Component,
 * for så ville Spring Boot også køre den som et almindeligt filter uden for sikkerhedskæden.
 */
public class LoginAttemptFilter extends OncePerRequestFilter {

    private final LoginAttemptService attempts;

    public LoginAttemptFilter(LoginAttemptService attempts) {
        this.attempts = attempts;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !("POST".equals(request.getMethod()) && "/login".equals(request.getServletPath()));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (attempts.loginBlocked(request.getParameter("username"), request.getRemoteAddr())) {
            response.sendRedirect("/login?locked");
            return;
        }
        chain.doFilter(request, response);
    }
}

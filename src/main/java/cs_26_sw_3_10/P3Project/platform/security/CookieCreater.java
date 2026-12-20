package cs_26_sw_3_10.P3Project.platform.security;

import cs_26_sw_3_10.P3Project.platform.sql.SqlHandler;                 
import cs_26_sw_3_10.P3Project.platform.sql.data.Cookies;
import cs_26_sw_3_10.P3Project.platform.sql.data.Users;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.UUID;


@Service
public class CookieCreater {
    private static final String COOKIE_NAME = "skip_2FA";
    private static final Duration LIFETIME = Duration.ofHours(24);
    
    private final SecureRandom random = new SecureRandom();
    
    public void remember(String username, HttpServletRequest req, HttpServletResponse res) {
         purgeExpired();
           
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        UUID id = UUID.randomUUID();
        Long expires = Instant.now().plus(LIFETIME).getEpochSecond();
                
        Cookies cookie = new Cookies(id, username, token, expires, userAgent(req) );
        try {
            SqlHandler.Insert(cookie);
        } catch (SQLException e) {
            throw new IllegalStateException("Database error while saving device", e);
        }

        Cookie ServerCookie = new Cookie(COOKIE_NAME, id + "." + token);
        ServerCookie.setHttpOnly(true);
        ServerCookie.setSecure(req.isSecure());
        ServerCookie.setPath("/");
        ServerCookie.setMaxAge((int) LIFETIME.toSeconds());
        res.addCookie(ServerCookie);
    }

 /** True if this browser has a valid, unexpired token for this user. */
     public boolean isRemembered(String username, HttpServletRequest req) {   
        String[] parts = readCookie(req);
        if (parts == null) return false;

        try {
            ArrayList<Cookies> rows = SqlHandler.Select(
                    Cookies.class, " id = '" + parts[0] + "'");
            if (rows.isEmpty()) return false;

            Cookies e = rows.get(0);
            if (Instant.now().getEpochSecond() >= e.expiration) {
                forget(req);
                return false;
            }
            return e.username.trim().equals(username)
                    && MessageDigest.isEqual(
                            e.token.trim().getBytes(StandardCharsets.UTF_8),
                            parts[1].getBytes(StandardCharsets.UTF_8))
                    && e.useragent.trim().equals(userAgent(req).trim());
        } catch (SQLException | NumberFormatException ex) {
            ex.printStackTrace();
            return false;   // on any error, fall back to asking for the 2FA code
        }
    }
    
    
    
    /** Removes this browser's token. */
    public void forget(HttpServletRequest req) {
        String[] parts = readCookie(req);
        if (parts == null) return;
        try {
            SqlHandler.Delete(Cookies.class, " id = '" + parts[0] + "'");
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }
    
        /** Returns {id, token} from the cookie, or null if missing or malformed. */
    private String[] readCookie(HttpServletRequest req) {
        if (req.getCookies() == null) return null;
        for (Cookie c : req.getCookies()) {
            if (!COOKIE_NAME.equals(c.getName())) continue;
            String[] parts = c.getValue().split("\\.", 2);
            if (parts.length != 2) return null;
            try {
                UUID.fromString(parts[0]);   // rejects anything that isn't a UUID, so it is safe in the query
            } catch (IllegalArgumentException ex) {
                return null;
            }
            return parts;
        }
        return null;
    }

    
      //deletes all the expired cookies in the database
       private void purgeExpired() {
        try {
            SqlHandler.Delete(Cookies.class,
                    " CAST(expiration AS BIGINT) <= " + Instant.now().getEpochSecond());
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }
    
    
  private String userAgent(HttpServletRequest req) {
        String ua = req.getHeader("User-Agent");
        return ua == null ? "" : ua;
    }
}
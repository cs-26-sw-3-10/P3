package cs_26_sw_3_10.P3Project.platform.sql.data;
import java.util.UUID;


public class Cookies extends TableData {
    
    public UUID id;
    public String username;
    @Encrypted public String token; 
    public Long expiration;

    public Cookies() {}

    public Cookies(UUID id, String username, String token,
                             Long expiration) {
        this.id = id;
        this.username = username;
        this.token = token;
        this.expiration = expiration;
    }
}

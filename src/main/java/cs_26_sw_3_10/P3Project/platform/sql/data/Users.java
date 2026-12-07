package cs_26_sw_3_10.P3Project.platform.sql.data;

import java.util.UUID;

/**
 * Java container for the "Users" table elements in the SQL database
 */
public class Users extends TableData {
    /**
     * The unique user id
     */
    public UUID id;
    /**
     * The name of the user
     */
    public String name;
    /**
     * Kodeordet som bcrypt-hash ({bcrypt}...), se UserService
     */
    public String password;
    /**
     * Authenticator application token (2FA-hemmeligheden). Krypteret i databasen.
     */
    @Encrypted
    public String totpsecret;

    /** Bruges af SqlHandler.Select, som udfylder felterne bagefter */
    public Users() {
    }

    public Users(UUID id, String name, String password, String totpsecret) {
        this.id = id;
        this.name = name;
        this.password = password;
        this.totpsecret = totpsecret;
    }

    public Users(String id, String name, String password, String totpsecret) {
        this.id = UUID.fromString(id);
        this.name = name;
        this.password = password;
        this.totpsecret = totpsecret;
    }

}
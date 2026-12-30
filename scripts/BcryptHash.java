import org.springframework.security.crypto.bcrypt.BCrypt;

/**
 * Generates a BCrypt ($2a$10$...) hash from DEMO_PASSWORD_TO_HASH.
 * Password is read strictly from the environment variable (never CLI args or stdout).
 */
public class BcryptHash {
    public static void main(String[] args) {
        String password = System.getenv("DEMO_PASSWORD_TO_HASH");
        if (password == null || password.length() < 8) {
            System.err.println("DEMO_PASSWORD_TO_HASH must be set and at least 8 characters.");
            System.exit(1);
        }
        String hash = BCrypt.hashpw(password, BCrypt.gensalt(10));
        System.out.print(hash);
    }
}

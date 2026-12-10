package ma.youcode.affiliatelink.affiliate.service;

import ma.youcode.affiliatelink.affiliate.config.AffiliateProperties;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HexFormat;

/**
 * R-09: HMAC-SHA256(ip, secret), hex encoded (64 chars). The clear IP must never reach the database or the logs.
 */
@Component
public class IpHasher {

    private static final String ALGORITHM = "HmacSHA256";

    private final SecretKeySpec key;

    public IpHasher(AffiliateProperties properties) {
        String secret = properties.ipHashSecret();
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("affiliate.ip-hash-secret (AFFILIATE_IP_HASH_SECRET) must be set");
        }
        this.key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), ALGORITHM);
    }

    public String hash(String ip) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(key);
            return HexFormat.of().formatHex(mac.doFinal(ip.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            // never include the ip in the message
            throw new IllegalStateException("Could not compute the IP hash", e);
        }
    }
}

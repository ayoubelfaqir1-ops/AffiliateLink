package ma.youcode.affiliatelink.affiliate.service;

import ma.youcode.affiliatelink.affiliate.config.AffiliateProperties;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HexFormat;

@Service
public class IpHashService {

    private static final String ALGORITHM = "HmacSHA256";
    private final SecretKeySpec keySpec;

    public IpHashService(AffiliateProperties properties) {
        String secret = properties.ipHashSecret();
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("affiliate.ip-hash-secret (AFFILIATE_IP_HASH_SECRET) must be set");
        }
        this.keySpec = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), ALGORITHM);
    }

    public String hash(String ipAddress) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(keySpec);
            byte[] digest = mac.doFinal(ipAddress.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Failed to compute HMAC-SHA256 IP hash", ex);
        }
    }
}

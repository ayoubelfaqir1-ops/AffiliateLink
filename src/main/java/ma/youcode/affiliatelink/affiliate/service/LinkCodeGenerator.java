package ma.youcode.affiliatelink.affiliate.service;

import org.springframework.stereotype.Component;

import java.security.SecureRandom;

/**
 * Generates the random part of an affiliate link: /r/{code}.
 * Rule R-05 / decision D-14: 10 characters, base62 (0-9, a-z, A-Z), from SecureRandom, so codes can't be guessed.
 */
@Component
public class LinkCodeGenerator {

    static final String ALPHABET = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ";
    static final int LENGTH = 10;

    private final SecureRandom random = new SecureRandom();

    public String generate() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < LENGTH; i++) {
            int index = random.nextInt(ALPHABET.length());
            char c = ALPHABET.charAt(index);
            sb.append(c);
        }
        return sb.toString();
    }
}
